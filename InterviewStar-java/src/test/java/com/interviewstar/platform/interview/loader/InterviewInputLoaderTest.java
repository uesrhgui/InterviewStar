package com.interviewstar.platform.interview.loader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.interviewstar.platform.common.exception.BusinessException;
import com.interviewstar.platform.config.PlatformProperties;
import com.interviewstar.platform.service.questions.loader.DocumentLoader;
import java.io.ByteArrayInputStream;
import java.lang.reflect.Constructor;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

/**
 * 面试输入加载安全测试，覆盖纯文本、URL 提取、SSRF、DNS 重绑定、跳转和响应大小。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class InterviewInputLoaderTest {

    private static final String LOADER_CLASS =
            "com.interviewstar.platform.interview.loader.InterviewInputLoader";

    private DocumentLoader documentLoader;
    private ChatModel chatModel;
    private PlatformProperties properties;

    /**
     * 初始化不会访问真实服务的依赖替身。
     */
    @BeforeEach
    void setUp() {
        required();
        documentLoader = mock(DocumentLoader.class);
        chatModel = mock(ChatModel.class);
        properties = new PlatformProperties();
    }

    /**
     * 验证普通 JD/简历文本原样返回且不调用网络或模型。
     */
    @Test
    void plainTextPassesThroughWithoutNetworkOrModel() throws Exception {
        Object loader = loader(mock(HttpClient.class));
        assertThat(callResolve(loader, "原始 JD 文本")).isEqualTo("原始 JD 文本");
        verify(chatModel, times(0)).call(any(Prompt.class));
    }

    /**
     * 验证 file 协议、环回、内网、链路本地和云元数据地址在请求前被拒绝。
     */
    @Test
    void rejectsNonHttpAndPrivateNetworkAddresses() throws Exception {
        Object loader = loader(mock(HttpClient.class));
        for (String url : List.of("file:///etc/passwd", "ftp://example.com/jd", "http://127.0.0.1/jd",
                "http://localhost/jd", "http://10.0.0.1/jd", "http://169.254.169.254/latest/meta-data")) {
            assertThatThrownBy(() -> callResolve(loader, url))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("地址");
        }
    }

    /**
     * 验证成功抓取后保留旧 LLM 提取 JD 流程并清理 HTML。
     */
    @Test
    void validPublicUrlUsesOldLlmExtractionFlow() throws Exception {
        HttpClient client = mock(HttpClient.class);
        try (MockedStatic<InetAddress> ignored = stubPublicDns("example.com")) {
            HttpResponse<java.io.InputStream> response = response(200, "<html>招聘 Java 工程师</html>", null);
            when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);
            when(chatModel.call(any(Prompt.class))).thenReturn(new ChatResponse(
                    List.of(new Generation(new AssistantMessage("提取后的 JD")))));
            Object loader = loader(client);

            assertThat(callResolve(loader, "https://example.com/jd")).isEqualTo("提取后的 JD");
        }
    }

    /**
     * 验证同一主机在跳转后 DNS 变为环回地址时会被重新校验并阻止。
     */
    @Test
    void dnsRebindingOnRedirectIsRejectedBeforeSecondRequest() throws Exception {
        HttpClient client = mock(HttpClient.class);
        InetAddress publicAddress = InetAddress.getByAddress("example.com", new byte[] {93, (byte) 184, (byte) 216, 34});
        InetAddress loopback = InetAddress.getByAddress("example.com", new byte[] {127, 0, 0, 1});
        try (MockedStatic<InetAddress> dns = Mockito.mockStatic(InetAddress.class, Mockito.CALLS_REAL_METHODS)) {
            dns.when(() -> InetAddress.getAllByName("example.com"))
                    .thenReturn(new InetAddress[] {publicAddress})
                    .thenReturn(new InetAddress[] {loopback});
            HttpResponse<java.io.InputStream> redirect = response(302, "", "http://example.com/private");
            when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(redirect);
            Object loader = loader(client);

            assertThatThrownBy(() -> callResolve(loader, "http://example.com/start"))
                    .isInstanceOf(BusinessException.class);
            verify(client, times(1)).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
        }
    }

    /**
     * 验证跳转次数有硬上限，不会无限跟随。
     */
    @Test
    void redirectsAreLimited() throws Exception {
        HttpClient client = mock(HttpClient.class);
        try (MockedStatic<InetAddress> ignored = stubPublicDns("example.com")) {
            HttpResponse<java.io.InputStream> redirect = response(302, "", "https://example.com/next");
            when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(redirect);
            Object loader = loader(client);

            assertThatThrownBy(() -> callResolve(loader, "https://example.com/start"))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("跳转");
            verify(client, times(4)).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
        }
    }

    /**
     * 验证响应体超过配置上限时明确失败，而非完整读入后静默截断。
     */
    @Test
    void oversizedResponseIsRejected() throws Exception {
        HttpClient client = mock(HttpClient.class);
        try (MockedStatic<InetAddress> ignored = stubPublicDns("example.com")) {
            HttpResponse<java.io.InputStream> response = response(200, "超出大小限制的响应", null);
            when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);
            Object loader = loader(client);
            Object interview = properties.getClass().getMethod("getInterview").invoke(properties);
            interview.getClass().getMethod("setMaxResponseBytes", int.class).invoke(interview, 8);

            assertThatThrownBy(() -> callResolve(loader, "https://example.com/large"))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("大小");
        }
    }

    /**
     * 创建带可控 HTTP 客户端的真实输入加载器。
     *
     * @param client HTTP 客户端
     * @return 加载器
     * @throws Exception 反射创建失败时抛出
     */
    private Object loader(HttpClient client) throws Exception {
        Class<?> type = required();
        Constructor<?> constructor = type.getDeclaredConstructor(
                DocumentLoader.class, ChatModel.class, PlatformProperties.class, HttpClient.class);
        constructor.setAccessible(true);
        return constructor.newInstance(documentLoader, chatModel, properties, client);
    }

    /**
     * 调用统一输入解析方法。
     *
     * @param loader 加载器
     * @param input 输入
     * @return 解析文本
     * @throws Exception 调用失败时抛出
     */
    private String callResolve(Object loader, String input) throws Exception {
        try {
            return (String) loader.getClass().getMethod("resolveInput", String.class).invoke(loader, input);
        } catch (java.lang.reflect.InvocationTargetException exception) {
            if (exception.getCause() instanceof Exception cause) {
                throw cause;
            }
            throw exception;
        }
    }

    /**
     * 创建可控 HTTP 响应。
     *
     * @param status 状态码
     * @param body 响应体
     * @param location 跳转地址
     * @return 响应替身
     */
    @SuppressWarnings("unchecked")
    private HttpResponse<java.io.InputStream> response(int status, String body, String location) {
        HttpResponse<java.io.InputStream> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)));
        when(response.uri()).thenReturn(URI.create("https://example.com/start"));
        java.net.http.HttpHeaders headers = location == null
                ? java.net.http.HttpHeaders.of(java.util.Map.of(), (left, right) -> true)
                : java.net.http.HttpHeaders.of(java.util.Map.of("Location", List.of(location)), (left, right) -> true);
        when(response.headers()).thenReturn(headers);
        return response;
    }

    /**
     * 将指定主机固定为公网测试地址。
     *
     * @param host 主机名
     * @throws Exception 地址创建失败时抛出
     */
    private MockedStatic<InetAddress> stubPublicDns(String host) throws Exception {
        InetAddress address = InetAddress.getByAddress(host, new byte[] {93, (byte) 184, (byte) 216, 34});
        MockedStatic<InetAddress> dns = Mockito.mockStatic(InetAddress.class, Mockito.CALLS_REAL_METHODS);
        dns.when(() -> InetAddress.getAllByName(host)).thenReturn(new InetAddress[] {address});
        return dns;
    }

    /**
     * 加载目标类型。
     *
     * @return 加载器类型
     */
    private Class<?> required() {
        try {
            return Class.forName(LOADER_CLASS);
        } catch (ClassNotFoundException exception) {
            return Assertions.fail("缺少待实现的面试输入加载器", exception);
        }
    }
}
