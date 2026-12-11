package com.interviewstar.platform.interview.loader;

import com.interviewstar.platform.common.exception.BusinessException;
import com.interviewstar.platform.common.exception.ErrorCode;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Authenticator;
import java.net.CookieHandler;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandler;
import java.net.http.HttpResponse.PushPromiseHandler;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * 仅服务面试 URL 输入的固定地址 HTTP 客户端，校验 DNS 结果后连接并复检实际 Socket 对端。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
final class PinnedHttpClient extends HttpClient {

    private static final int CONNECT_TIMEOUT_MILLIS = 10_000;
    private static final int READ_TIMEOUT_MILLIS = 15_000;

    private final Predicate<InetAddress> publicAddressValidator;
    private final SocketConnector socketConnector;
    private final int maxResponseBytes;

    /**
     * 创建使用真实 Socket 的固定地址客户端。
     *
     * @param publicAddressValidator 公网地址校验器
     * @param maxResponseBytes 最大响应字节数
     */
    PinnedHttpClient(Predicate<InetAddress> publicAddressValidator, int maxResponseBytes) {
        this(publicAddressValidator, PinnedHttpClient::openSocket, maxResponseBytes);
    }

    /**
     * 创建可替换连接边界的客户端，供安全测试注入假 Socket。
     *
     * @param publicAddressValidator 公网地址校验器
     * @param socketConnector Socket 连接器
     */
    PinnedHttpClient(Predicate<InetAddress> publicAddressValidator, SocketConnector socketConnector) {
        this(publicAddressValidator, socketConnector, 1024 * 1024);
    }

    /**
     * 创建完整客户端。
     *
     * @param publicAddressValidator 公网地址校验器
     * @param socketConnector Socket 连接器
     * @param maxResponseBytes 最大响应字节数
     */
    PinnedHttpClient(Predicate<InetAddress> publicAddressValidator,
                     SocketConnector socketConnector, int maxResponseBytes) {
        this.publicAddressValidator = publicAddressValidator;
        this.socketConnector = socketConnector;
        this.maxResponseBytes = maxResponseBytes;
    }

    /**
     * 打开 TCP 或带主机名 SNI/证书校验的 TLS Socket。
     *
     * @param address 已校验地址
     * @param port 端口
     * @param host 原始主机名
     * @param tls 是否 HTTPS
     * @return 已连接 Socket
     * @throws IOException 连接或 TLS 握手失败时抛出
     */
    private static Socket openSocket(InetAddress address, int port, String host, boolean tls) throws IOException {
        Socket raw = new Socket();
        raw.connect(new InetSocketAddress(address, port), CONNECT_TIMEOUT_MILLIS);
        raw.setSoTimeout(READ_TIMEOUT_MILLIS);
        if (!tls) {
            return raw;
        }
        SSLSocket ssl = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault())
                .createSocket(raw, host, port, true);
        SSLParameters parameters = ssl.getSSLParameters();
        parameters.setEndpointIdentificationAlgorithm("HTTPS");
        parameters.setServerNames(List.of(new SNIHostName(host)));
        ssl.setSSLParameters(parameters);
        ssl.startHandshake();
        return ssl;
    }

    /**
     * 发送仅用于 BodyHandlers.ofInputStream 的 GET 请求，并在返回前执行固定地址连接与限长读取。
     *
     * @param request HTTP 请求
     * @param bodyHandler 响应处理器，本内部实现仅支持输入流约定
     * @param <T> 响应体类型
     * @return HTTP 响应
     * @throws IOException 网络读写失败时抛出
     */
    @Override
    @SuppressWarnings("unchecked")
    public <T> HttpResponse<T> send(HttpRequest request, BodyHandler<T> bodyHandler) throws IOException {
        URI uri = request.uri();
        String host = uri.getHost();
        if (host == null || uri.getScheme() == null) {
            throw new IOException("URL 缺少协议或主机");
        }
        InetAddress[] addresses = InetAddress.getAllByName(host);
        if (addresses.length == 0 || !publicAddressValidator.test(addresses[0])) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "URL 地址指向非公网网络");
        }
        InetAddress selected = addresses[0];
        boolean tls = "https".equalsIgnoreCase(uri.getScheme());
        int port = uri.getPort() > 0 ? uri.getPort() : (tls ? 443 : 80);
        Socket socket = socketConnector.connect(selected, port, host, tls);
        try {
            InetAddress actual = socket.getInetAddress();
            if (actual == null || !selected.equals(actual) || !publicAddressValidator.test(actual)) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "URL 实际连接地址未通过安全校验");
            }
            String path = uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
            if (uri.getRawQuery() != null && !uri.getRawQuery().isEmpty()) {
                path += "?" + uri.getRawQuery();
            }
            String requestText = "GET " + path + " HTTP/1.1\r\n"
                    + "Host: " + host + (uri.getPort() > 0 ? ":" + uri.getPort() : "") + "\r\n"
                    + "User-Agent: InterviewStar/1.0\r\n"
                    + "Accept: text/html,text/plain\r\n"
                    + "Connection: close\r\n\r\n";
            OutputStream output = socket.getOutputStream();
            output.write(requestText.getBytes(StandardCharsets.ISO_8859_1));
            output.flush();
            BufferedInputStream input = new BufferedInputStream(socket.getInputStream());
            String statusLine = readLine(input, 8192);
            if (statusLine == null || statusLine.isBlank()) {
                throw new IOException("URL 未返回有效状态行");
            }
            String[] parts = statusLine.split(" ", 3);
            int status = Integer.parseInt(parts[1]);
            Map<String, List<String>> headerMap = readHeaders(input);
            byte[] body = readBody(input, headerMap, status);
            HttpHeaders headers = HttpHeaders.of(headerMap, (name, value) -> true);
            return (HttpResponse<T>) new PinnedHttpResponse(request, status, headers, body);
        } finally {
            try {
                socket.close();
            } catch (IOException ignored) {
                // 响应已经读取或校验失败，关闭异常不改变主结果。
            }
        }
    }

    /**
     * 异步发送不受支持，面试输入链路只使用同步有界调用。
     *
     * @param request 请求
     * @param bodyHandler 响应处理器
     * @param <T> 响应类型
     * @return 始终异常完成的 Future
     */
    @Override
    public <T> CompletableFuture<HttpResponse<T>> sendAsync(HttpRequest request, BodyHandler<T> bodyHandler) {
        return CompletableFuture.failedFuture(new UnsupportedOperationException("不支持异步 URL 抓取"));
    }

    /**
     * 带推送回调的异步发送不受支持。
     *
     * @param request 请求
     * @param bodyHandler 响应处理器
     * @param pushPromiseHandler 推送处理器
     * @param <T> 响应类型
     * @return 始终异常完成的 Future
     */
    @Override
    public <T> CompletableFuture<HttpResponse<T>> sendAsync(HttpRequest request, BodyHandler<T> bodyHandler,
                                                             PushPromiseHandler<T> pushPromiseHandler) {
        return CompletableFuture.failedFuture(new UnsupportedOperationException("不支持异步 URL 抓取"));
    }

    /**
     * 读取响应头并保留多值字段。
     *
     * @param input 输入流
     * @return 响应头 Map
     * @throws IOException 读取失败时抛出
     */
    private Map<String, List<String>> readHeaders(BufferedInputStream input) throws IOException {
        Map<String, List<String>> headers = new HashMap<>();
        String line;
        while ((line = readLine(input, 8192)) != null && !line.isEmpty()) {
            int colon = line.indexOf(':');
            if (colon > 0) {
                headers.computeIfAbsent(line.substring(0, colon).trim(), key -> new ArrayList<>())
                        .add(line.substring(colon + 1).trim());
            }
        }
        return headers;
    }

    /**
     * 按 Content-Length、chunked 或连接结束读取响应体，并在超过上限时立即失败。
     *
     * @param input 输入流
     * @param headers 响应头
     * @param status HTTP 状态
     * @return 最多达到上限的响应字节
     * @throws IOException 读取失败时抛出
     */
    private byte[] readBody(BufferedInputStream input, Map<String, List<String>> headers, int status)
            throws IOException {
        if (status == 204 || status == 304) {
            return new byte[0];
        }
        String transferEncoding = header(headers, "Transfer-Encoding");
        if (transferEncoding != null && transferEncoding.toLowerCase().contains("chunked")) {
            return readChunked(input);
        }
        String contentLength = header(headers, "Content-Length");
        if (contentLength != null) {
            int length = Integer.parseInt(contentLength);
            if (length > maxResponseBytes) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "URL 响应大小超过限制");
            }
            byte[] body = input.readNBytes(length);
            if (body.length != length) {
                throw new IOException("URL 响应体不完整");
            }
            return body;
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        return readUntilLimit(input, output);
    }

    /**
     * 读取 chunked 响应并逐块执行总大小限制。
     *
     * @param input 输入流
     * @return 解码后的响应体
     * @throws IOException 读取失败时抛出
     */
    private byte[] readChunked(BufferedInputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        while (true) {
            String sizeLine = readLine(input, 8192);
            if (sizeLine == null) {
                throw new IOException("chunked 响应缺少块长度");
            }
            int semicolon = sizeLine.indexOf(';');
            int size = Integer.parseInt((semicolon >= 0 ? sizeLine.substring(0, semicolon) : sizeLine).trim(), 16);
            if (size == 0) {
                return output.toByteArray();
            }
            if (output.size() + size > maxResponseBytes) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "URL 响应大小超过限制");
            }
            byte[] chunk = input.readNBytes(size);
            if (chunk.length != size) {
                throw new IOException("chunked 响应块不完整");
            }
            output.write(chunk);
            input.readNBytes(2);
        }
    }

    /**
     * 无长度响应持续读取到 EOF，并限制总字节数。
     *
     * @param input 输入流
     * @param output 输出缓冲
     * @return 响应字节
     * @throws IOException 读取失败时抛出
     */
    private byte[] readUntilLimit(InputStream input, ByteArrayOutputStream output) throws IOException {
        byte[] buffer = new byte[8192];
        int read;
        while ((read = input.read(buffer)) >= 0) {
            if (output.size() + read > maxResponseBytes) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "URL 响应大小超过限制");
            }
            output.write(buffer, 0, read);
        }
        return output.toByteArray();
    }

    /**
     * 读取一行 ASCII HTTP 文本并限制行长度。
     *
     * @param input 输入流
     * @param maxBytes 最大行长
     * @return 不含 CRLF 的文本，EOF 无数据时返回 null
     * @throws IOException 读取失败或行过长时抛出
     */
    private String readLine(InputStream input, int maxBytes) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        int previous = -1;
        int current;
        while ((current = input.read()) >= 0) {
            if (previous == '\r' && current == '\n') {
                byte[] bytes = line.toByteArray();
                return new String(bytes, 0, Math.max(0, bytes.length - 1), StandardCharsets.ISO_8859_1);
            }
            if (line.size() >= maxBytes) {
                throw new IOException("HTTP 响应行过长");
            }
            line.write(current);
            previous = current;
        }
        return line.size() == 0 ? null : line.toString(StandardCharsets.ISO_8859_1);
    }

    /**
     * 大小写不敏感地读取单个响应头。
     *
     * @param headers 响应头
     * @param name 名称
     * @return 第一个值，不存在返回 null
     */
    private String header(Map<String, List<String>> headers, String name) {
        return headers.entrySet().stream()
                .filter(entry -> entry.getKey().equalsIgnoreCase(name))
                .map(Map.Entry::getValue).filter(values -> !values.isEmpty())
                .map(values -> values.get(0)).findFirst().orElse(null);
    }

    /**
     * 返回空 CookieHandler。
     *
     * @return 空 Optional
     */
    @Override
    public Optional<CookieHandler> cookieHandler() {
        return Optional.empty();
    }

    /**
     * 返回连接超时。
     *
     * @return 10 秒
     */
    @Override
    public Optional<Duration> connectTimeout() {
        return Optional.of(Duration.ofMillis(CONNECT_TIMEOUT_MILLIS));
    }

    /**
     * 返回不自动跟随跳转策略，由 InputLoader 逐跳处理。
     *
     * @return NEVER
     */
    @Override
    public Redirect followRedirects() {
        return Redirect.NEVER;
    }

    /**
     * 返回不使用代理。
     *
     * @return 空 Optional
     */
    @Override
    public Optional<ProxySelector> proxy() {
        return Optional.empty();
    }

    /**
     * 返回默认 TLS 上下文。
     *
     * @return SSLContext
     */
    @Override
    public SSLContext sslContext() {
        try {
            return SSLContext.getDefault();
        } catch (Exception exception) {
            throw new IllegalStateException("无法初始化 TLS 上下文", exception);
        }
    }

    /**
     * 返回默认 TLS 参数。
     *
     * @return SSLParameters
     */
    @Override
    public SSLParameters sslParameters() {
        return sslContext().getDefaultSSLParameters();
    }

    /**
     * 返回空认证器。
     *
     * @return 空 Optional
     */
    @Override
    public Optional<Authenticator> authenticator() {
        return Optional.empty();
    }

    /**
     * 返回 HTTP/1.1。
     *
     * @return HTTP_1_1
     */
    @Override
    public Version version() {
        return Version.HTTP_1_1;
    }

    /**
     * 返回空执行器，表示调用线程同步执行。
     *
     * @return 空 Optional
     */
    @Override
    public Optional<java.util.concurrent.Executor> executor() {
        return Optional.empty();
    }

    /**
     * Socket 连接边界，便于测试注入假连接。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @FunctionalInterface
    interface SocketConnector {
        /**
         * 连接指定已校验地址。
         *
         * @param address 地址
         * @param port 端口
         * @param host 原始主机名
         * @param tls 是否 TLS
         * @return 已连接 Socket
         * @throws IOException 连接失败时抛出
         */
        Socket connect(InetAddress address, int port, String host, boolean tls) throws IOException;
    }

    /**
     * 已完整读取响应体的内部 HTTP 响应。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private static final class PinnedHttpResponse implements HttpResponse<InputStream> {
        private final HttpRequest request;
        private final int status;
        private final HttpHeaders headers;
        private final byte[] body;

        /**
         * 创建响应。
         *
         * @param request 原请求
         * @param status 状态码
         * @param headers 响应头
         * @param body 响应字节
         */
        private PinnedHttpResponse(HttpRequest request, int status, HttpHeaders headers, byte[] body) {
            this.request = request;
            this.status = status;
            this.headers = headers;
            this.body = body;
        }

        /**
         * 返回状态码。
         *
         * @return 状态码
         */
        @Override
        public int statusCode() {
            return status;
        }

        /**
         * 返回原请求。
         *
         * @return 请求
         */
        @Override
        public HttpRequest request() {
            return request;
        }

        /**
         * 无自动跳转，因此没有前序响应。
         *
         * @return 空 Optional
         */
        @Override
        public Optional<HttpResponse<InputStream>> previousResponse() {
            return Optional.empty();
        }

        /**
         * 返回响应头。
         *
         * @return 响应头
         */
        @Override
        public HttpHeaders headers() {
            return headers;
        }

        /**
         * 返回字节输入流。
         *
         * @return 响应体
         */
        @Override
        public InputStream body() {
            return new ByteArrayInputStream(body);
        }

        /**
         * 未保留 SSLSession，返回空。
         *
         * @return 空 Optional
         */
        @Override
        public Optional<SSLSession> sslSession() {
            return Optional.empty();
        }

        /**
         * 返回请求 URI。
         *
         * @return URI
         */
        @Override
        public URI uri() {
            return request.uri();
        }

        /**
         * 返回 HTTP/1.1。
         *
         * @return HTTP_1_1
         */
        @Override
        public Version version() {
            return Version.HTTP_1_1;
        }
    }
}
