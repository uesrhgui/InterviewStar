package com.interviewstar.platform.interview.loader;

import com.interviewstar.platform.common.exception.BusinessException;
import com.interviewstar.platform.common.exception.ErrorCode;
import com.interviewstar.platform.config.PlatformProperties;
import com.interviewstar.platform.service.questions.loader.DocumentLoader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Component;

/**
 * 面试输入加载器，保留旧纯文本、[FILE:] 和 URL 提取流程，并增加 URL 网络安全边界。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Slf4j
@Component
public class InterviewInputLoader {

    private final DocumentLoader documentLoader;
    private final ChatModel chatModel;
    private final PlatformProperties properties;
    private final HttpClient httpClient;

    /**
     * 创建使用默认安全 HTTP 客户端的输入加载器。
     *
     * @param documentLoader 既有文档加载器
     * @param chatModel 聊天模型
     * @param properties 平台配置
     */
    @org.springframework.beans.factory.annotation.Autowired
    public InterviewInputLoader(DocumentLoader documentLoader, ChatModel chatModel, PlatformProperties properties) {
        this(documentLoader, chatModel, properties, new PinnedHttpClient(
                InterviewInputLoader::isPublicAddress, properties.getInterview().getMaxResponseBytes()));
    }

    /**
     * 创建带可控 HTTP 客户端的加载器，供框架配置及安全测试使用。
     *
     * @param documentLoader 文档加载器
     * @param chatModel 聊天模型
     * @param properties 平台配置
     * @param httpClient HTTP 客户端
     */
    InterviewInputLoader(DocumentLoader documentLoader, ChatModel chatModel,
                         PlatformProperties properties, HttpClient httpClient) {
        this.documentLoader = documentLoader;
        this.chatModel = chatModel;
        this.properties = properties;
        this.httpClient = httpClient;
    }

    /**
     * 解析纯文本、[FILE:filename]base64 或 HTTP(S) URL 输入，失败时明确报错而不伪装为有效原文。
     *
     * @param input 原始输入
     * @return 提取后的文本
     */
    public String resolveInput(String input) {
        if (input == null) {
            return "";
        }
        if (input.startsWith("[FILE:")) {
            int endBracket = input.indexOf(']');
            if (endBracket <= 6) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "文件输入格式错误");
            }
            try {
                return documentLoader.parseBase64File(
                        input.substring(6, endBracket), input.substring(endBracket + 1));
            } catch (Exception exception) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "文件输入解析失败");
            }
        }
        if (looksLikeUrl(input)) {
            return extractJDFromURL(input);
        }
        return input;
    }

    /**
     * 抓取并清理 URL 内容，只接受 HTTP(S)、公网地址、有限跳转和受限响应体。
     *
     * @param url 原始 URL
     * @return 页面正文
     */
    private String fetchURL(String url) {
        URI current = URI.create(url);
        int redirects = 0;
        while (true) {
            current = validatePublicAddress(current);
            try {
                HttpRequest request = HttpRequest.newBuilder(current)
                        .timeout(Duration.ofSeconds(15))
                        .header("User-Agent", "Mozilla/5.0 (compatible; InterviewStar/1.0)")
                        .GET()
                        .build();
                HttpResponse<InputStream> response = httpClient.send(
                        request, HttpResponse.BodyHandlers.ofInputStream());
                int status = response.statusCode();
                if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                    response.body().close();
                    if (redirects >= properties.getInterview().getMaxRedirects()) {
                        throw new BusinessException(ErrorCode.PARAMS_ERROR, "URL 跳转次数过多");
                    }
                    String location = response.headers().firstValue("Location")
                            .orElseThrow(() -> new BusinessException(ErrorCode.PARAMS_ERROR, "URL 跳转地址缺失"));
                    current = current.resolve(location);
                    redirects++;
                    continue;
                }
                if (status != 200) {
                    response.body().close();
                    throw new BusinessException(ErrorCode.OPERATION_ERROR, "URL 地址抓取失败");
                }
                try (InputStream body = response.body()) {
                    String text = readLimited(body, properties.getInterview().getMaxResponseBytes());
                    return text.replaceAll("<script[^>]*>[\\s\\S]*?</script>", "")
                            .replaceAll("<style[^>]*>[\\s\\S]*?</style>", "")
                            .replaceAll("<[^>]+>", " ")
                            .replaceAll("\\s+", " ")
                            .trim();
                }
            } catch (BusinessException exception) {
                throw exception;
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "URL 地址抓取被中断");
            } catch (Exception exception) {
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "URL 地址抓取失败");
            }
        }
    }

    /**
     * 保留旧 WebLoader 的 LLM 提取 Prompt，对过长网页截取 10000 字符后提取 JD 正文。
     *
     * @param url JD URL
     * @return 提取文本
     */
    private String extractJDFromURL(String url) {
        String rawText = fetchURL(url);
        if (rawText.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "URL 地址未包含有效内容");
        }
        if (rawText.length() > 10000) {
            rawText = rawText.substring(0, 10000);
        }
        String prompt = """
                以下是通过浏览器从招聘网页抓取的页面内容，其中包含职位描述（JD）以及一些无关的导航、广告等内容。
                请提取出完整的职位描述部分，包括：岗位名称、工作职责、任职要求、技术栈要求等。
                只输出 JD 正文，不要输出其他内容。

                原始页面内容：
                """ + rawText;
        ChatResponse response = chatModel.call(new Prompt(prompt));
        String content = response.getResult().getOutput().getText();
        String lower = content.toLowerCase();
        for (String marker : List.of("无法提取", "无法识别", "未包含", "不包含", "没有找到", "错误页", "err_")) {
            if (lower.contains(marker)) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "该链接未包含有效的职位描述，请直接粘贴文本");
            }
        }
        return content;
    }

    /**
     * 校验协议、主机和全部 DNS 地址，每次请求及每次跳转均重新执行。
     *
     * @param uri 待访问 URI
     * @return 已校验 URI
     */
    private URI validatePublicAddress(URI uri) {
        String scheme = uri.getScheme();
        if (scheme == null || !("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                || uri.getHost() == null || uri.getUserInfo() != null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "URL 地址协议或格式不受支持");
        }
        String host = uri.getHost();
        if (host.startsWith("[") && host.endsWith("]")) {
            host = host.substring(1, host.length() - 1);
        }
        try {
            InetAddress[] addresses = InetAddress.getAllByName(host);
            if (addresses.length == 0) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "URL 地址无法解析");
            }
            for (InetAddress address : addresses) {
                if (!isPublicAddress(address)) {
                    throw new BusinessException(ErrorCode.PARAMS_ERROR, "URL 地址指向非公网网络");
                }
            }
            return uri;
        } catch (BusinessException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "URL 地址无法解析");
        }
    }

    /**
     * 拒绝环回、内网、链路本地、保留、组播、运营商 NAT 和文档示例地址。
     *
     * @param address 解析地址
     * @return 公网地址返回 true
     */
    static boolean isPublicAddress(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return false;
        }
        byte[] bytes = address.getAddress();
        if (bytes.length == 4) {
            int first = Byte.toUnsignedInt(bytes[0]);
            int second = Byte.toUnsignedInt(bytes[1]);
            int third = Byte.toUnsignedInt(bytes[2]);
            if (first == 0 || first >= 224 || (first == 100 && second >= 64 && second <= 127)
                    || (first == 192 && second == 0 && third == 2)
                    || (first == 198 && (second == 18 || second == 19 || (second == 51 && third == 100)))
                    || (first == 203 && second == 0 && third == 113)) {
                return false;
            }
        } else if (bytes.length == 16) {
            int first = Byte.toUnsignedInt(bytes[0]);
            if ((first & 0xfe) == 0xfc) {
                return false;
            }
        }
        return true;
    }

    /**
     * 流式读取响应并在超过上限时立即失败，不先完整读入内存。
     *
     * @param body 响应流
     * @param maxBytes 最大字节数
     * @return UTF-8 文本
     * @throws IOException 读取失败时抛出
     */
    private String readLimited(InputStream body, int maxBytes) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream(Math.min(maxBytes, 8192));
        byte[] buffer = new byte[8192];
        int total = 0;
        int read;
        while ((read = body.read(buffer)) >= 0) {
            total += read;
            if (total > maxBytes) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "URL 响应大小超过限制");
            }
            output.write(buffer, 0, read);
        }
        return output.toString(StandardCharsets.UTF_8);
    }

    /**
     * 判断输入是否具有 URI scheme，非 HTTP(S) 也会进入安全校验并被拒绝。
     *
     * @param input 输入文本
     * @return 含 URI scheme 返回 true
     */
    private boolean looksLikeUrl(String input) {
        return input.matches("^[a-zA-Z][a-zA-Z0-9+.-]*://.*$");
    }
}
