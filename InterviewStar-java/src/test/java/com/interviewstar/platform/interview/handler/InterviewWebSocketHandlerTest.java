package com.interviewstar.platform.interview.handler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.platform.common.exception.BusinessException;
import com.interviewstar.platform.common.exception.ErrorCode;
import com.interviewstar.platform.config.PlatformProperties;
import com.interviewstar.platform.interview.graph.InterviewCallbacks;
import com.interviewstar.platform.interview.graph.InterviewInterruptedException;
import com.interviewstar.platform.interview.graph.InterviewOrchestrator;
import com.interviewstar.platform.interview.graph.UserQuitException;
import com.interviewstar.platform.interview.model.InterviewSession;
import com.interviewstar.platform.mapper.interviews.InterviewSessionMapper;
import java.lang.reflect.Method;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

/**
 * 面试 WebSocket 生命周期测试，验证票据、消息绑定、回答退出、同进程重连和超时/重启中断。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class InterviewWebSocketHandlerTest {

    private static final String HANDLER =
            "com.interviewstar.platform.interview.handler.InterviewWebSocketHandler";

    private WebSocketTicketService ticketService;
    private InterviewOrchestrator orchestrator;
    private InterviewSessionMapper sessionMapper;
    private ExecutorService executor;
    private PlatformProperties properties;
    private Object handler;
    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 创建真实 WebSocket 处理器和可控编排、票据及持久化边界。
     *
     * @throws Exception 反射创建失败时抛出
     */
    @BeforeEach
    void setUp() throws Exception {
        Class<?> type = required();
        ticketService = mock(WebSocketTicketService.class);
        orchestrator = mock(InterviewOrchestrator.class);
        sessionMapper = mock(InterviewSessionMapper.class);
        executor = Executors.newSingleThreadExecutor();
        properties = new PlatformProperties();
        handler = type.getConstructor(WebSocketTicketService.class, InterviewOrchestrator.class,
                        InterviewSessionMapper.class, ExecutorService.class, PlatformProperties.class,
                        ObjectMapper.class, Class.forName("com.interviewstar.platform.metrics.PlatformMetrics"))
                .newInstance(ticketService, orchestrator, sessionMapper, executor, properties, objectMapper,
                        new com.interviewstar.platform.metrics.PlatformMetrics(
                                new io.micrometer.core.instrument.simple.SimpleMeterRegistry()));
    }

    /**
     * 关闭测试执行器。
     *
     * @throws InterruptedException 等待中断时抛出
     */
    @AfterEach
    void tearDown() throws InterruptedException {
        executor.shutdownNow();
        executor.awaitTermination(5, TimeUnit.SECONDS);
    }

    /**
     * 验证一次性票据在连接时消费，重复或无效票据连接被关闭。
     */
    @Test
    void handshakeConsumesTicketAndRejectsInvalidConnection() throws Exception {
        SessionProbe probe = connect("short-ticket", 7L, 11L);
        assertThat(probe.messages()).anySatisfy(message -> assertThat(message.path("type").asText()).isEqualTo("connected"));

        when(ticketService.consume("used")).thenThrow(new BusinessException(ErrorCode.NOT_LOGIN_ERROR, "票据无效"));
        WebSocketSession rejected = mockSession("rejected", new ArrayList<>()).session();
        call("afterConnectionEstablished", rejected);
        verify(rejected).close(CloseStatus.POLICY_VIOLATION);
    }

    /**
     * 验证所有客户端消息必须绑定当次 interviewId，不匹配时不会启动其他面试。
     */
    @Test
    void startInterviewRequiresBoundInterviewId() throws Exception {
        SessionProbe probe = connect("ticket", 7L, 11L);

        text(probe.session(), "{\"type\":\"start_interview\",\"interviewId\":999}");
        verify(orchestrator, never()).run(anyLong(), any());
        assertThat(probe.messages()).anySatisfy(message -> {
            assertThat(message.path("type").asText()).isEqualTo("error");
            assertThat(message.path("interviewId").asLong()).isEqualTo(11L);
        });

        text(probe.session(), "{\"type\":\"start_interview\",\"interviewId\":11}");
        verify(orchestrator, timeout(2000)).run(eq(11L), any(InterviewCallbacks.class));
    }

    /**
     * 验证同进程断线后重新签发一次性票据，可恢复原等待问题并继续提交回答。
     */
    @Test
    void reconnectWithinTenMinutesResumesPendingAnswer() throws Exception {
        CountDownLatch waiting = new CountDownLatch(1);
        CountDownLatch answered = new CountDownLatch(1);
        doAnswer(invocation -> {
            InterviewCallbacks callbacks = invocation.getArgument(1);
            callbacks.onQuestion(1, "等待回答的问题");
            waiting.countDown();
            String answer = callbacks.getUserAnswer();
            if ("重连后的回答".equals(answer)) {
                answered.countDown();
            }
            return null;
        }).when(orchestrator).run(anyLong(), any(InterviewCallbacks.class));
        SessionProbe first = connect("first", 7L, 11L);
        text(first.session(), "{\"type\":\"start_interview\",\"interviewId\":11}");
        assertThat(waiting.await(2, TimeUnit.SECONDS)).isTrue();
        call("afterConnectionClosed", first.session(), CloseStatus.NORMAL);

        SessionProbe second = connect("second", 7L, 11L);
        text(second.session(), "{\"type\":\"answer\",\"interviewId\":11,\"content\":\"重连后的回答\"}");

        assertThat(answered.await(2, TimeUnit.SECONDS)).isTrue();
        assertThat(second.messages()).anySatisfy(message -> {
            assertThat(message.path("type").asText()).isEqualTo("question");
            assertThat(message.path("content").asText()).isEqualTo("等待回答的问题");
        });
    }

    /**
     * 验证第二连接建立后，旧连接的回答会被拒绝，新连接不会被陈旧 answerPending 锁死。
     */
    @Test
    void staleConnectionAnswerCannotBlockCurrentConnection() throws Exception {
        CountDownLatch waiting = new CountDownLatch(1);
        CountDownLatch answered = new CountDownLatch(1);
        doAnswer(invocation -> {
            InterviewCallbacks callbacks = invocation.getArgument(1);
            callbacks.onQuestion(1, "问题");
            waiting.countDown();
            if ("当前连接回答".equals(callbacks.getUserAnswer())) {
                answered.countDown();
            }
            return null;
        }).when(orchestrator).run(anyLong(), any(InterviewCallbacks.class));
        SessionProbe first = connect("first", 7L, 11L);
        text(first.session(), "{\"type\":\"start_interview\",\"interviewId\":11}");
        assertThat(waiting.await(2, TimeUnit.SECONDS)).isTrue();
        SessionProbe second = connect("second", 7L, 11L);

        text(first.session(), "{\"type\":\"answer\",\"interviewId\":11,\"content\":\"旧连接回答\"}");
        text(second.session(), "{\"type\":\"answer\",\"interviewId\":11,\"content\":\"当前连接回答\"}");

        assertThat(answered.await(2, TimeUnit.SECONDS)).isTrue();
    }

    /**
     * 验证被新连接取代的旧连接不能重新启动面试，运行状态检查在监视器内完成。
     */
    @Test
    void staleConnectionCannotStartInterview() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        doAnswer(invocation -> {
            started.countDown();
            return null;
        }).when(orchestrator).run(anyLong(), any(InterviewCallbacks.class));
        SessionProbe first = connect("first", 7L, 11L);
        SessionProbe second = connect("second", 7L, 11L);
        assertThat(second.session().getId()).isNotEqualTo(first.session().getId());

        text(first.session(), "{\"type\":\"start_interview\",\"interviewId\":11}");

        assertThat(started.await(300, TimeUnit.MILLISECONDS)).isFalse();
    }

    /**
     * 验证用户主动退出通过原回答队列进入旧 UserQuitException 流程。
     */
    @Test
    void quitInterviewUsesExistingUserQuitProtocol() throws Exception {
        CountDownLatch quit = new CountDownLatch(1);
        CountDownLatch answerWaiting = new CountDownLatch(1);
        doAnswer(invocation -> {
            InterviewCallbacks callbacks = invocation.getArgument(1);
            callbacks.onQuestion(1, "问题");
            answerWaiting.countDown();
            try {
                callbacks.getUserAnswer();
            } catch (UserQuitException exception) {
                quit.countDown();
            }
            return null;
        }).when(orchestrator).run(anyLong(), any(InterviewCallbacks.class));
        SessionProbe probe = connect("ticket", 7L, 11L);
        text(probe.session(), "{\"type\":\"start_interview\",\"interviewId\":11}");
        assertThat(answerWaiting.await(2, TimeUnit.SECONDS)).isTrue();

        text(probe.session(), "{\"type\":\"quit_interview\",\"interviewId\":11}");

        assertThat(quit.await(2, TimeUnit.SECONDS)).isTrue();
    }

    /**
     * 验证断线等待超过配置窗口后标记 INTERRUPTED，不保留虚假的在线状态。
     */
    @Test
    void disconnectTimeoutMarksInterviewInterrupted() throws Exception {
        properties.getInterview().setReconnectTimeout(Duration.ofMillis(50));
        CountDownLatch waiting = new CountDownLatch(1);
        doAnswer(invocation -> {
            InterviewCallbacks callbacks = invocation.getArgument(1);
            callbacks.onQuestion(1, "问题");
            waiting.countDown();
            callbacks.getUserAnswer();
            return null;
        }).when(orchestrator).run(anyLong(), any(InterviewCallbacks.class));
        InterviewSession session = new InterviewSession();
        session.setId(11L);
        session.setUserId(7L);
        session.setStatus("INTERVIEWING");
        when(sessionMapper.selectById(11L)).thenReturn(session);
        SessionProbe probe = connect("ticket", 7L, 11L);
        text(probe.session(), "{\"type\":\"start_interview\",\"interviewId\":11}");
        assertThat(waiting.await(2, TimeUnit.SECONDS)).isTrue();

        call("afterConnectionClosed", probe.session(), CloseStatus.NORMAL);

        ArgumentCaptor<InterviewSession> captor = ArgumentCaptor.forClass(InterviewSession.class);
        verify(sessionMapper, timeout(2000).atLeastOnce()).updateById(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo("INTERRUPTED");
    }

    /**
     * 验证模型规划期间也能立即终止，不等待当前 LLM 调用返回或消费回答队列。
     */
    @Test
    void quitDuringModelPlanningImmediatelyCompletesAndMarksTerminated() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        doAnswer(invocation -> {
            started.countDown();
            new CountDownLatch(1).await();
            return null;
        }).when(orchestrator).run(anyLong(), any(InterviewCallbacks.class));
        InterviewSession session = new InterviewSession();
        session.setId(11L);
        session.setUserId(7L);
        session.setStatus("PLANNING");
        when(sessionMapper.selectById(11L)).thenReturn(session);
        SessionProbe probe = connect("ticket", 7L, 11L);
        text(probe.session(), "{\"type\":\"start_interview\",\"interviewId\":11}");
        assertThat(started.await(2, TimeUnit.SECONDS)).isTrue();

        text(probe.session(), "{\"type\":\"quit_interview\",\"interviewId\":11}");

        awaitMessageType(probe, "interview_complete");
        ArgumentCaptor<InterviewSession> captor = ArgumentCaptor.forClass(InterviewSession.class);
        verify(sessionMapper, timeout(2000).atLeastOnce()).updateById(captor.capture());
        assertThat(captor.getAllValues().stream().map(InterviewSession::getStatus))
                .contains("TERMINATED");
    }

    /**
     * 等待探针收到指定类型消息。
     *
     * @param probe 会话探针
     * @param type 消息类型
     * @throws InterruptedException 等待中断时抛出
     */
    private void awaitMessageType(SessionProbe probe, String type) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 2000;
        while (System.currentTimeMillis() < deadline) {
            if (probe.messages().stream().anyMatch(message -> type.equals(message.path("type").asText()))) {
                return;
            }
            Thread.sleep(20);
        }
        Assertions.fail("未收到消息类型: " + type);
    }

    /**
     * 验证应用重启时将活动会话闭合为 INTERRUPTED，INIT 尚未开始的会话不受影响。
     */
    @Test
    void applicationRestartMarksActiveSessionsInterrupted() throws Exception {
        InterviewSession planning = new InterviewSession();
        planning.setId(11L);
        planning.setStatus("PLANNING");
        InterviewSession interviewing = new InterviewSession();
        interviewing.setId(12L);
        interviewing.setStatus("INTERVIEWING");
        when(sessionMapper.selectList(any())).thenReturn(List.of(planning, interviewing));

        Method method = handler.getClass().getDeclaredMethod("onApplicationReady");
        method.setAccessible(true);
        method.invoke(handler);

        assertThat(planning.getStatus()).isEqualTo("INTERRUPTED");
        assertThat(interviewing.getStatus()).isEqualTo("INTERRUPTED");
    }

    /**
     * 建立票据绑定并创建已连接会话探针。
     *
     * @param ticket 一次性票据
     * @param userId 用户 ID
     * @param interviewId 面试 ID
     * @return 会话探针
     * @throws Exception 反射调用失败时抛出
     */
    private SessionProbe connect(String ticket, Long userId, Long interviewId) throws Exception {
        when(ticketService.consume(ticket)).thenReturn(new WebSocketTicketService.TicketBinding(userId, interviewId));
        List<JsonNode> messages = new ArrayList<>();
        SessionProbe probe = mockSession(ticket, messages);
        call("afterConnectionEstablished", probe.session());
        return probe;
    }

    /**
     * 创建记录发送消息的 WebSocketSession 替身。
     *
     * @param ticket 票据
     * @param messages 消息记录
     * @return 会话探针
     * @throws Exception URI 创建失败时抛出
     */
    private SessionProbe mockSession(String ticket, List<JsonNode> messages) throws Exception {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getId()).thenReturn(UUID.randomUUID().toString());
        when(session.getUri()).thenReturn(URI.create("/ws/interview?ticket=" + ticket));
        when(session.isOpen()).thenReturn(true);
        doAnswer(invocation -> {
            String payload = invocation.getArgument(0, TextMessage.class).getPayload();
            messages.add(objectMapper.readTree(payload));
            return null;
        }).when(session).sendMessage(any(TextMessage.class));
        return new SessionProbe(session, messages);
    }

    /**
     * 向真实处理器发送文本消息。
     *
     * @param session 会话
     * @param payload JSON 文本
     * @throws Exception 反射调用失败时抛出
     */
    private void text(WebSocketSession session, String payload) throws Exception {
        Method method = handler.getClass().getDeclaredMethod("handleTextMessage", WebSocketSession.class, TextMessage.class);
        method.setAccessible(true);
        method.invoke(handler, session, new TextMessage(payload));
    }

    /**
     * 调用公开连接生命周期方法。
     *
     * @param name 方法名
     * @param arguments 参数
     * @throws Exception 反射调用失败时抛出
     */
    private void call(String name, Object... arguments) throws Exception {
        for (Method method : handler.getClass().getMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == arguments.length) {
                method.invoke(handler, arguments);
                return;
            }
        }
        throw new NoSuchMethodException(name);
    }

    /**
     * 加载目标处理器。
     *
     * @return 类型
     */
    private Class<?> required() {
        try {
            return Class.forName(HANDLER);
        } catch (ClassNotFoundException exception) {
            return Assertions.fail("缺少待实现的面试 WebSocket 处理器", exception);
        }
    }

    /**
     * 测试会话与消息记录。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private record SessionProbe(WebSocketSession session, List<JsonNode> messages) {
    }
}
