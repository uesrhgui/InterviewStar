package com.interviewstar.interview.handler;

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
import com.interviewstar.interview.common.exception.BusinessException;
import com.interviewstar.interview.common.exception.ErrorCode;
import com.interviewstar.interview.config.PlatformProperties;
import com.interviewstar.interview.graph.InterviewCallbacks;
import com.interviewstar.interview.graph.InterviewOrchestrator;
import com.interviewstar.interview.graph.UserQuitException;
import com.interviewstar.interview.mapper.interviews.InterviewSessionMapper;
import com.interviewstar.interview.metrics.PlatformMetrics;
import com.interviewstar.interview.model.InterviewSession;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

/**
 * 面试 WebSocket 生命周期测试，验证票据绑定、重连、断线超时、主动退出和启动恢复开关。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class InterviewWebSocketHandlerTest {

    private WebSocketTicketService ticketService;
    private InterviewOrchestrator orchestrator;
    private InterviewSessionMapper sessionMapper;
    private ExecutorService executor;
    private PlatformProperties properties;
    private InterviewWebSocketHandler handler;
    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 创建真实 WebSocket 处理器和可控编排、票据及持久化边界。
     */
    @BeforeEach
    void setUp() {
        ticketService = mock(WebSocketTicketService.class);
        orchestrator = mock(InterviewOrchestrator.class);
        sessionMapper = mock(InterviewSessionMapper.class);
        executor = Executors.newSingleThreadExecutor();
        properties = new PlatformProperties();
        handler = new InterviewWebSocketHandler(
                ticketService,
                orchestrator,
                sessionMapper,
                executor,
                properties,
                objectMapper,
                new PlatformMetrics(new SimpleMeterRegistry()));
    }

    /**
     * 关闭测试执行器并等待线程退出。
     *
     * @throws InterruptedException 等待中断时抛出
     */
    @AfterEach
    void tearDown() throws InterruptedException {
        executor.shutdownNow();
        executor.awaitTermination(5, TimeUnit.SECONDS);
    }

    /**
     * 验证无效票据立即关闭连接，消息 interviewId 不匹配时不会启动其他面试。
     *
     * @throws Exception 请求或连接模拟失败时抛出
     */
    @Test
    void rejectsInvalidTicketAndMismatchedInterviewId() throws Exception {
        when(ticketService.consume("invalid"))
                .thenThrow(new BusinessException(ErrorCode.NOT_LOGIN_ERROR, "票据无效"));
        WebSocketSession rejected = mockSession("invalid", new ArrayList<>());
        handler.afterConnectionEstablished(rejected);
        verify(rejected).close(CloseStatus.POLICY_VIOLATION);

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
     * 验证十分钟窗口内重新连接会恢复等待中的问题并接受新连接的回答。
     *
     * @throws Exception 请求或连接模拟失败时抛出
     */
    @Test
    void reconnectWithinWindowResumesPendingAnswer() throws Exception {
        CountDownLatch waiting = new CountDownLatch(1);
        CountDownLatch answered = new CountDownLatch(1);
        doAnswer(invocation -> {
            InterviewCallbacks callbacks = invocation.getArgument(1);
            callbacks.onQuestion(1, "等待回答的问题");
            waiting.countDown();
            if ("重连后的回答".equals(callbacks.getUserAnswer())) {
                answered.countDown();
            }
            return null;
        }).when(orchestrator).run(anyLong(), any(InterviewCallbacks.class));

        SessionProbe first = connect("first", 7L, 11L);
        text(first.session(), "{\"type\":\"start_interview\",\"interviewId\":11}");
        assertThat(waiting.await(2, TimeUnit.SECONDS)).isTrue();
        handler.afterConnectionClosed(first.session(), CloseStatus.NORMAL);

        SessionProbe second = connect("second", 7L, 11L);
        text(second.session(), "{\"type\":\"answer\",\"interviewId\":11,\"content\":\"重连后的回答\"}");

        assertThat(answered.await(2, TimeUnit.SECONDS)).isTrue();
        assertThat(second.messages()).anySatisfy(message -> {
            assertThat(message.path("type").asText()).isEqualTo("question");
            assertThat(message.path("content").asText()).isEqualTo("等待回答的问题");
        });
    }

    /**
     * 验证断线超过重连窗口后会话被标记为 INTERRUPTED。
     *
     * @throws Exception 请求或连接模拟失败时抛出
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
        handler.afterConnectionClosed(probe.session(), CloseStatus.NORMAL);

        ArgumentCaptor<InterviewSession> captor = ArgumentCaptor.forClass(InterviewSession.class);
        verify(sessionMapper, timeout(2000).atLeastOnce()).updateById(captor.capture());
        assertThat(captor.getAllValues()).anySatisfy(updated ->
                assertThat(updated.getStatus()).isEqualTo("INTERRUPTED"));
    }

    /**
     * 验证 quit_interview 继续走既有 UserQuitException 协议并通知面试结束。
     *
     * @throws Exception 请求或连接模拟失败时抛出
     */
    @Test
    void quitInterviewUsesExistingProtocolAndCompletesConnection() throws Exception {
        CountDownLatch waiting = new CountDownLatch(1);
        CountDownLatch quit = new CountDownLatch(1);
        doAnswer(invocation -> {
            InterviewCallbacks callbacks = invocation.getArgument(1);
            callbacks.onQuestion(1, "问题");
            waiting.countDown();
            try {
                callbacks.getUserAnswer();
            } catch (UserQuitException exception) {
                quit.countDown();
            }
            return null;
        }).when(orchestrator).run(anyLong(), any(InterviewCallbacks.class));

        SessionProbe probe = connect("ticket", 7L, 11L);
        text(probe.session(), "{\"type\":\"start_interview\",\"interviewId\":11}");
        assertThat(waiting.await(2, TimeUnit.SECONDS)).isTrue();
        text(probe.session(), "{\"type\":\"quit_interview\",\"interviewId\":11}");

        assertThat(quit.await(2, TimeUnit.SECONDS)).isTrue();
        awaitMessageType(probe, "interview_complete");
    }

    /**
     * 验证启动恢复开关关闭时不会误中断其他实例承载的面试，开启后按契约标记活动会话。
     *
     * @throws Exception 模拟失败时抛出
     */
    @Test
    void applicationReadyRecoveryRespectsOwnershipSwitch() {
        properties.getInterview().setRecoveryEnabled(false);
        handler.onApplicationReady();
        verify(sessionMapper, never()).selectList(any());

        properties.getInterview().setRecoveryEnabled(true);
        InterviewSession planning = new InterviewSession();
        planning.setId(11L);
        planning.setStatus("PLANNING");
        InterviewSession interviewing = new InterviewSession();
        interviewing.setId(12L);
        interviewing.setStatus("INTERVIEWING");
        when(sessionMapper.selectList(any())).thenReturn(List.of(planning, interviewing));

        handler.onApplicationReady();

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
     * @throws Exception URI 创建或连接模拟失败时抛出
     */
    private SessionProbe connect(String ticket, Long userId, Long interviewId) throws Exception {
        when(ticketService.consume(ticket))
                .thenReturn(new WebSocketTicketService.TicketBinding(userId, interviewId));
        List<JsonNode> messages = new ArrayList<>();
        WebSocketSession session = mockSession(ticket, messages);
        handler.afterConnectionEstablished(session);
        return new SessionProbe(session, messages);
    }

    /**
     * 创建记录发送消息的 WebSocketSession 替身。
     *
     * @param ticket 票据
     * @param messages 消息记录
     * @return 会话替身
     * @throws Exception URI 创建失败时抛出
     */
    private WebSocketSession mockSession(String ticket, List<JsonNode> messages) throws Exception {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getId()).thenReturn(UUID.randomUUID().toString());
        when(session.getUri()).thenReturn(URI.create("/ws/interview?ticket=" + ticket));
        when(session.isOpen()).thenReturn(true);
        doAnswer(invocation -> {
            String payload = invocation.getArgument(0, TextMessage.class).getPayload();
            messages.add(objectMapper.readTree(payload));
            return null;
        }).when(session).sendMessage(any(TextMessage.class));
        return session;
    }

    /**
     * 向处理器发送文本消息。
     *
     * @param session WebSocket 会话
     * @param payload JSON 文本
     */
    private void text(WebSocketSession session, String payload) {
        handler.handleTextMessage(session, new TextMessage(payload));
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
        throw new AssertionError("未收到消息类型: " + type);
    }

    /**
     * 测试会话与消息记录。
     *
     * @param session WebSocket 会话
     * @param messages 已发送消息
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private record SessionProbe(WebSocketSession session, List<JsonNode> messages) {
    }
}
