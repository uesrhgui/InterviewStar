package com.interviewstar.platform.interview.loader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.interviewstar.platform.common.exception.BusinessException;
import com.interviewstar.platform.config.PlatformProperties;
import com.interviewstar.platform.service.questions.loader.DocumentLoader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Proxy;
import java.net.InetAddress;
import java.net.Socket;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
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

import java.util.List;

/**
 * 固定地址 HTTP 客户端测试，验证连接阶段重新解析、使用已选地址并复检真实对端。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class PinnedHttpClientTest {

    private static final String PINNED_CLIENT =
            "com.interviewstar.platform.interview.loader.PinnedHttpClient";
    private static final String CONNECTOR = PINNED_CLIENT + "$SocketConnector";

    private DocumentLoader documentLoader;
    private ChatModel chatModel;
    private PlatformProperties properties;
    private InetAddress publicOne;
    private InetAddress publicTwo;
    private InetAddress loopback;

    /**
     * 创建测试依赖和固定地址。
     *
     * @throws Exception 地址创建失败时抛出
     */
    @BeforeEach
    void setUp() throws Exception {
        documentLoader = mock(DocumentLoader.class);
        chatModel = mock(ChatModel.class);
        properties = new PlatformProperties();
        publicOne = InetAddress.getByAddress("example.com", new byte[] {93, (byte) 184, (byte) 216, 34});
        publicTwo = InetAddress.getByAddress("example.com", new byte[] {93, (byte) 184, (byte) 216, 35});
        loopback = InetAddress.getByAddress("example.com", new byte[] {127, 0, 0, 1});
    }

    /**
     * 验证输入校验和实际连接分别解析一次，连接器收到第二次校验后的同一地址，不发生第三次 DNS 解析。
     */
    @Test
    void connectsToAddressSelectedDuringConnectionValidation() throws Exception {
        AtomicReference<InetAddress> connected = new AtomicReference<>();
        HttpClient client = pinnedClient((address, peer) -> {
            connected.set(address);
            return socketWithPeer(peer);
        }, publicTwo);
        when(chatModel.call(anyPrompt())).thenReturn(new ChatResponse(
                List.of(new Generation(new AssistantMessage("JD 结果")))));

        try (MockedStatic<InetAddress> dns = Mockito.mockStatic(InetAddress.class, Mockito.CALLS_REAL_METHODS)) {
            java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
            dns.when(() -> InetAddress.getAllByName("example.com")).thenAnswer(invocation ->
                    calls.incrementAndGet() == 1 ? new InetAddress[] {publicOne} : new InetAddress[] {publicTwo});
            String result = resolve(client);
            assertThat(result).isEqualTo("JD 结果");
            assertThat(connected.get()).isEqualTo(publicTwo);
            assertThat(calls).hasValue(2);
        }
    }

    /**
     * 验证第二次 DNS 返回环回地址时不会建立连接。
     */
    @Test
    void rebindingDuringConnectionResolutionIsRejectedBeforeConnect() throws Exception {
        AtomicBoolean connectorCalled = new AtomicBoolean();
        HttpClient client = pinnedClient((address, peer) -> {
            connectorCalled.set(true);
            return socketWithPeer(peer);
        }, loopback);

        try (MockedStatic<InetAddress> dns = Mockito.mockStatic(InetAddress.class, Mockito.CALLS_REAL_METHODS)) {
            java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
            dns.when(() -> InetAddress.getAllByName("example.com")).thenAnswer(invocation ->
                    calls.incrementAndGet() == 1 ? new InetAddress[] {publicOne} : new InetAddress[] {loopback});
            assertThatThrownBy(() -> resolve(client)).isInstanceOf(BusinessException.class);
            assertThat(connectorCalled).isFalse();
        }
    }

    /**
     * 验证 Socket 建立后的真实对端为环回地址时会被关闭并拒绝。
     */
    @Test
    void actualSocketPeerIsRecheckedAfterConnect() throws Exception {
        AtomicReference<Socket> sockets = new AtomicReference<>();
        HttpClient client = pinnedClient((address, ignored) -> {
            Socket socket = socketWithPeer(loopback);
            sockets.set(socket);
            return socket;
        }, publicTwo);

        try (MockedStatic<InetAddress> ignored = publicDns()) {
            assertThatThrownBy(() -> resolve(client)).isInstanceOf(BusinessException.class);
            verify(sockets.get()).close();
        }
    }

    /**
     * 构造 DNS 第一次返回公网地址的静态作用域，后续返回值由测试覆盖。
     *
     * @return 静态 mock 作用域
     */
    private MockedStatic<InetAddress> publicDns() {
        MockedStatic<InetAddress> dns = Mockito.mockStatic(InetAddress.class, Mockito.CALLS_REAL_METHODS);
        dns.when(() -> InetAddress.getAllByName("example.com"))
                .thenReturn(new InetAddress[] {publicOne})
                .thenReturn(new InetAddress[] {publicTwo});
        return dns;
    }

    /**
     * 调用真实 InputLoader 解析 URL。
     *
     * @param client 固定地址客户端
     * @return 提取结果
     * @throws Exception 调用失败时抛出
     */
    private String resolve(HttpClient client) throws Exception {
        Class<?> loaderType = Class.forName("com.interviewstar.platform.interview.loader.InterviewInputLoader");
        Constructor<?> constructor = loaderType.getDeclaredConstructor(
                DocumentLoader.class, ChatModel.class, PlatformProperties.class, HttpClient.class);
        constructor.setAccessible(true);
        Object loader = constructor.newInstance(documentLoader, chatModel, properties, client);
        try {
            return (String) loaderType.getMethod("resolveInput", String.class)
                    .invoke(loader, "http://example.com/jd");
        } catch (java.lang.reflect.InvocationTargetException exception) {
            if (exception.getCause() instanceof Exception cause) {
                throw cause;
            }
            throw exception;
        }
    }

    /**
     * 创建固定地址客户端，用动态代理替代真实 SocketConnector。
     *
     * @param connector 连接函数
     * @param selectedPeer 正常情况下的对端地址
     * @return HTTP 客户端
     * @throws Exception 反射创建失败时抛出
     */
    private HttpClient pinnedClient(Connector connector, InetAddress selectedPeer) throws Exception {
        Class<?> clientType = required(PINNED_CLIENT);
        Class<?> connectorType = required(CONNECTOR);
        Object proxy = Proxy.newProxyInstance(connectorType.getClassLoader(), new Class<?>[] {connectorType},
                (ignored, method, args) -> {
                    if ("connect".equals(method.getName())) {
                        return connector.connect((InetAddress) args[0], selectedPeer);
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        Predicate<InetAddress> validator = address -> !address.isLoopbackAddress()
                && !address.isSiteLocalAddress() && !address.isLinkLocalAddress() && !address.isAnyLocalAddress();
        Constructor<?> constructor = clientType.getDeclaredConstructor(Predicate.class, connectorType);
        constructor.setAccessible(true);
        return (HttpClient) constructor.newInstance(validator, proxy);
    }

    /**
     * 创建带最小合法 HTTP 响应的假 Socket。
     *
     * @param peer 真实对端地址
     * @return Socket 替身
     * @throws Exception 流配置失败时抛出
     */
    private Socket socketWithPeer(InetAddress peer) throws Exception {
        Socket socket = mock(Socket.class);
        String body = "hello";
        String response = "HTTP/1.1 200 OK\r\nContent-Length: " + body.getBytes(StandardCharsets.UTF_8).length
                + "\r\nContent-Type: text/plain\r\nConnection: close\r\n\r\n" + body;
        when(socket.getInetAddress()).thenReturn(peer);
        when(socket.getInputStream()).thenReturn(new ByteArrayInputStream(response.getBytes(StandardCharsets.UTF_8)));
        when(socket.getOutputStream()).thenReturn(new ByteArrayOutputStream());
        return socket;
    }

    /**
     * 加载必须存在的固定客户端类型。
     *
     * @param name 类名
     * @return 类型
     */
    private Class<?> required(String name) {
        try {
            return Class.forName(name);
        } catch (ClassNotFoundException exception) {
            return Assertions.fail("缺少固定地址 HTTP 实现: " + name, exception);
        }
    }

    /**
     * 模型 Prompt 参数匹配器。
     *
     * @return Prompt 匹配器
     */
    private static Prompt anyPrompt() {
        return org.mockito.ArgumentMatchers.any(Prompt.class);
    }

    /**
     * 测试连接函数，仅保留地址和对端两个输入。
     */
    @FunctionalInterface
    private interface Connector {
        /**
         * 建立假连接。
         *
         * @param selected 已选地址
         * @param peer 对端地址
         * @return Socket
         * @throws Exception 创建失败时抛出
         */
        Socket connect(InetAddress selected, InetAddress peer) throws Exception;
    }
}
