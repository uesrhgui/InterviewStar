package com.interviewstar.platform.interview.handler;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.platform.config.PlatformProperties;
import com.interviewstar.platform.interview.graph.InterviewCallbacks;
import com.interviewstar.platform.interview.graph.InterviewInterruptedException;
import com.interviewstar.platform.interview.graph.InterviewOrchestrator;
import com.interviewstar.platform.interview.graph.UserQuitException;
import com.interviewstar.platform.interview.model.AnswerScore;
import com.interviewstar.platform.interview.model.ClientMsg;
import com.interviewstar.platform.interview.model.InterviewSession;
import com.interviewstar.platform.interview.model.ServerMsg;
import com.interviewstar.platform.mapper.interviews.InterviewSessionMapper;
import com.interviewstar.platform.metrics.PlatformMetrics;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/**
 * 面试 WebSocket 处理器，保留旧开始/回答/退出协议并增加票据绑定、有界执行和同进程断线重连。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Slf4j
@Component
public class InterviewWebSocketHandler extends TextWebSocketHandler {

    private final WebSocketTicketService ticketService;
    private final InterviewOrchestrator orchestrator;
    private final InterviewSessionMapper sessionMapper;
    private final ExecutorService interviewExecutor;
    private final PlatformProperties properties;
    private final ObjectMapper objectMapper;
    private final PlatformMetrics metrics;
    private final Map<Long, RuntimeState> runtimes = new ConcurrentHashMap<>();
    private final Map<String, RuntimeState> connections = new ConcurrentHashMap<>();

    /**
     * 创建面试 WebSocket 处理器。
     *
     * @param ticketService 一次性票据服务
     * @param orchestrator 面试编排器
     * @param sessionMapper 会话 Mapper
     * @param interviewExecutor 有界面试执行器
     * @param properties 平台配置
     * @param objectMapper JSON 转换器
     */
    public InterviewWebSocketHandler(WebSocketTicketService ticketService,
                                     InterviewOrchestrator orchestrator,
                                     InterviewSessionMapper sessionMapper,
                                     @org.springframework.beans.factory.annotation.Qualifier("interviewExecutor")
                                     ExecutorService interviewExecutor,
                                     PlatformProperties properties,
                                     ObjectMapper objectMapper,
                                     PlatformMetrics metrics) {
        this.ticketService = ticketService;
        this.orchestrator = orchestrator;
        this.sessionMapper = sessionMapper;
        this.interviewExecutor = interviewExecutor;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.metrics = metrics;
    }

    /**
     * 消费一次性票据并绑定用户和面试，重连时恢复同进程运行状态与当前等待问题。
     *
     * @param session WebSocket 会话
     */
    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        try {
            WebSocketTicketService.TicketBinding binding = ticketService.consume(ticket(session));
            RuntimeState runtime = runtimes.computeIfAbsent(binding.interviewId(),
                    id -> new RuntimeState(binding.interviewId(), binding.userId()));
            if (runtime.finished || !runtime.userId.equals(binding.userId())) {
                session.close(CloseStatus.POLICY_VIOLATION);
                return;
            }
            synchronized (runtime) {
                runtime.connection = session;
                runtime.connectionId = session.getId();
                runtime.disconnectedAt = null;
                runtime.disconnectedConnectionId = null;
                runtime.answerPending = false;
            }
            connections.put(session.getId(), runtime);
            metrics.setWsActiveSessions(connections.size());
            send(session, ServerMsg.builder().type("connected").content("连接成功")
                    .interviewId(runtime.interviewId).build());
            if (runtime.waitingForAnswer && runtime.lastQuestion != null) {
                send(session, ServerMsg.builder().type("question").questionNum(runtime.lastQuestionNumber)
                        .content(runtime.lastQuestion).interviewId(runtime.interviewId).build());
            }
        } catch (Exception exception) {
            try {
                session.close(CloseStatus.POLICY_VIOLATION);
            } catch (IOException closeException) {
                log.warn("[WS] 无效票据连接关闭失败: {}", closeException.getMessage());
            }
        }
    }

    /**
     * 关闭连接时保留运行状态和回答队列，并唤醒等待线程计算重连剩余时间。
     *
     * @param session WebSocket 会话
     * @param status 关闭状态
     */
    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        RuntimeState runtime = connections.remove(session.getId());
        metrics.setWsActiveSessions(connections.size());
        if (runtime == null) {
            return;
        }
        synchronized (runtime) {
            if (runtime.connection == session) {
                runtime.connection = null;
                runtime.disconnectedAt = Instant.now();
                runtime.disconnectedConnectionId = session.getId();
                runtime.answerPending = false;
                runtime.events.clear();
                runtime.events.offer(new AnswerEvent("disconnect", "", session.getId()));
            }
        }
    }

    /**
     * 处理 start_interview、answer 和 quit_interview，所有消息必须匹配连接绑定的 interviewId。
     *
     * @param session WebSocket 会话
     * @param message 文本消息
     */
    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        RuntimeState runtime = connections.get(session.getId());
        if (runtime == null) {
            return;
        }
        try {
            ClientMsg client = objectMapper.readValue(message.getPayload(), ClientMsg.class);
            if (client.getInterviewId() == null || !runtime.interviewId.equals(client.getInterviewId())) {
                sendError(runtime, "消息 interviewId 与当前连接不匹配");
                return;
            }
            switch (client.getType() == null ? "" : client.getType()) {
                case "start_interview" -> startInterview(runtime, session.getId());
                case "answer" -> submitAnswer(runtime, client.getContent(), session.getId());
                case "quit_interview" -> quitInterview(runtime, session.getId());
                default -> sendError(runtime, "未知消息类型");
            }
        } catch (Exception exception) {
            sendError(runtime, "消息处理失败");
        }
    }

    /**
     * 应用重启后将正在规划、问答或评估的会话标记为 INTERRUPTED，INIT 尚未开始记录保持不变。
     */
    @EventListener(ApplicationReadyEvent.class)
    void onApplicationReady() {
        if (!properties.getInterview().isRecoveryEnabled()) {
            return;
        }
        try {
            List<InterviewSession> active = sessionMapper.selectList(new QueryWrapper<InterviewSession>()
                    .in("status", "PLANNING", "INTERVIEWING", "EVALUATING"));
            for (InterviewSession session : active) {
                session.setStatus("INTERRUPTED");
                session.setErrorCode("INTERRUPTED");
                session.setFinishedAt(java.time.LocalDateTime.now());
                sessionMapper.updateById(session);
            }
        } catch (DataAccessException exception) {
            log.warn("[WS] 重启恢复检查失败: {}", exception.getMessage());
        }
    }

    /**
     * 向有界执行器提交面试，拒绝重复开始并在队列满时返回忙状态。
     *
     * @param runtime 运行状态
     */
    private void startInterview(RuntimeState runtime, String connectionId) {
        synchronized (runtime) {
            if (!connectionId.equals(runtime.connectionId)) {
                sendError(runtime, "旧连接不能启动当前面试");
                return;
            }
            if (runtime.running || runtime.finished) {
                sendError(runtime, "面试已在进行中或已结束");
                return;
            }
            runtime.running = true;
        }
        try {
            runtime.future = interviewExecutor.submit(() -> {
                try {
                    orchestrator.run(runtime.interviewId, callbacks(runtime));
                } catch (InterviewInterruptedException exception) {
                    if (!runtime.finished) {
                        markStatus(runtime.interviewId, "INTERRUPTED");
                    }
                } catch (Exception exception) {
                    if (!runtime.finished) {
                        log.warn("[WS] 面试执行失败: {}", exception.getMessage());
                        markStatus(runtime.interviewId, "FAILED");
                        sendError(runtime, "面试流程失败");
                    }
                } finally {
                    runtime.running = false;
                    runtime.finished = true;
                    runtime.waitingForAnswer = false;
                    if (runtime.connection != null) {
                        send(runtime.connection, ServerMsg.builder().type("interview_complete")
                                .interviewId(runtime.interviewId).build());
                    }
                    runtimes.remove(runtime.interviewId, runtime);
                }
            });
        } catch (RejectedExecutionException exception) {
            runtime.running = false;
            sendError(runtime, "面试服务繁忙，请稍后重试");
        }
    }

    /**
     * 提交当前连接的一次回答，重复提交不会被缓存成下一题答案。
     *
     * @param runtime 运行状态
     * @param content 回答内容
     * @param connectionId 连接 ID
     */
    private void submitAnswer(RuntimeState runtime, String content, String connectionId) {
        synchronized (runtime) {
            if (!connectionId.equals(runtime.connectionId)) {
                sendError(runtime, "旧连接不能提交当前面试回答");
                return;
            }
            if (!runtime.running || !runtime.waitingForAnswer) {
                sendError(runtime, "当前没有等待回答的问题");
                return;
            }
            if (runtime.answerPending) {
                sendError(runtime, "当前回答已提交，请勿重复发送");
                return;
            }
            runtime.answerPending = true;
            runtime.events.offer(new AnswerEvent("answer", content == null ? "" : content, connectionId));
        }
    }

    /**
     * 清除未消费回答并发送主动退出事件，保留旧 UserQuitException 语义。
     *
     * @param runtime 运行状态
     * @param connectionId 连接 ID
     */
    private void quitInterview(RuntimeState runtime, String connectionId) {
        synchronized (runtime) {
            if (!connectionId.equals(runtime.connectionId)) {
                sendError(runtime, "旧连接不能终止当前面试");
                return;
            }
            if (!runtime.running) {
                sendError(runtime, "当前没有进行中的面试");
                return;
            }
            runtime.events.clear();
            runtime.answerPending = false;
            runtime.events.offer(new AnswerEvent("quit", "", connectionId));
            if (!runtime.waitingForAnswer) {
                Future<?> future = runtime.future;
                if (future != null) {
                    future.cancel(true);
                }
                runtime.running = false;
                runtime.finished = true;
                markStatus(runtime.interviewId, "TERMINATED");
                send(runtime.connection, ServerMsg.builder().type("stage_change").stage("terminated")
                        .message("面试已终止").interviewId(runtime.interviewId).build());
                send(runtime.connection, ServerMsg.builder().type("interview_complete")
                        .interviewId(runtime.interviewId).build());
                runtimes.remove(runtime.interviewId, runtime);
            }
        }
    }

    /**
     * 创建旧协议回调，将面试事件绑定到当前 interviewId。
     *
     * @param runtime 运行状态
     * @return 回调
     */
    private InterviewCallbacks callbacks(RuntimeState runtime) {
        return new InterviewCallbacks() {
            /**
             * 推送阶段变化。
             *
             * @param stage 阶段
             * @param message 消息
             */
            @Override
            public void onStageChange(String stage, String message) {
                if (runtime.connection != null) {
                    send(runtime.connection, ServerMsg.builder().type("stage_change").stage(stage)
                            .message(message).interviewId(runtime.interviewId).build());
                }
            }

            /**
             * 推送带批次数量的阶段变化。
             *
             * @param stage 阶段
             * @param message 消息
             * @param current 已处理数量
             * @param total 总数量
             */
            @Override
            public void onStageChange(String stage, String message, int current, int total) {
                if (runtime.connection != null) {
                    send(runtime.connection, ServerMsg.builder().type("stage_change").stage(stage)
                            .message(message).current(current).total(total)
                            .interviewId(runtime.interviewId).build());
                }
            }

            /**
             * 保存并重连可恢复当前题目，然后推送题目。
             *
             * @param questionNum 题号
             * @param content 内容
             */
            @Override
            public void onQuestion(int questionNum, String content) {
                if (questionNum > 0) {
                    runtime.lastQuestionNumber = questionNum;
                    runtime.lastQuestion = content;
                    runtime.waitingForAnswer = true;
                    runtime.answerPending = false;
                }
                if (runtime.connection != null) {
                    send(runtime.connection, ServerMsg.builder().type("question").questionNum(questionNum)
                            .content(content).interviewId(runtime.interviewId).build());
                }
            }

            /**
             * 推送带总题数的题目事件。
             *
             * @param questionNum 题号
             * @param content 内容
             * @param total 总题数
             */
            @Override
            public void onQuestion(int questionNum, String content, int total) {
                if (questionNum > 0) {
                    runtime.lastQuestionNumber = questionNum;
                    runtime.lastQuestion = content;
                    runtime.waitingForAnswer = true;
                    runtime.answerPending = false;
                }
                if (runtime.connection != null) {
                    send(runtime.connection, ServerMsg.builder().type("question").questionNum(questionNum)
                            .content(content).total(total).interviewId(runtime.interviewId).build());
                }
            }

            /**
             * 推送真实评分，不处理失败分数。
             *
             * @param score 评分
             */
            @Override
            public void onScore(AnswerScore score) {
                if (runtime.connection != null) {
                    send(runtime.connection, ServerMsg.builder().type("score").score(score.getScore())
                            .feedback(score.getFeedback()).keyPointsHit(score.getKeyPointsHit())
                            .keyPointsMissed(score.getKeyPointsMissed()).scoreStatus("SCORED")
                            .interviewId(runtime.interviewId).build());
                }
            }

            /**
             * 保留 Phase 8 报告回调。
             *
             * @param report 报告
             */
            @Override
            public void onReport(String report) {
                if (runtime.connection != null) {
                    send(runtime.connection, ServerMsg.builder().type("report").content(report)
                            .interviewId(runtime.interviewId).build());
                }
            }

            /**
             * 保留 Phase 8 复习计划回调。
             *
             * @param plan 计划
             */
            @Override
            public void onReviewPlan(String plan) {
                if (runtime.connection != null) {
                    send(runtime.connection, ServerMsg.builder().type("review_plan").content(plan)
                            .interviewId(runtime.interviewId).build());
                }
            }

            /**
             * 在同进程回答队列上等待，断线后仅保留配置窗口内的重连能力。
             *
             * @return 用户回答
             * @throws InterruptedException 线程中断
             * @throws UserQuitException 主动退出
             * @throws InterviewInterruptedException 断线超时
             */
            @Override
            public String getUserAnswer() throws InterruptedException, UserQuitException, InterviewInterruptedException {
                runtime.waitingForAnswer = true;
                while (true) {
                    AnswerEvent event;
                    if (runtime.connection == null) {
                        Instant disconnected = runtime.disconnectedAt;
                        if (disconnected == null) {
                            throw new InterviewInterruptedException();
                        }
                        long remaining = remainingMillis(disconnected);
                        if (remaining <= 0) {
                            throw new InterviewInterruptedException();
                        }
                        event = runtime.events.poll(remaining, TimeUnit.MILLISECONDS);
                        if (event == null) {
                            throw new InterviewInterruptedException();
                        }
                    } else {
                        event = runtime.events.take();
                    }
                    if ("disconnect".equals(event.kind())) {
                        continue;
                    }
                    if (runtime.connection == null || !runtime.connectionId.equals(event.connectionId())) {
                        runtime.answerPending = false;
                        continue;
                    }
                    runtime.answerPending = false;
                    runtime.waitingForAnswer = false;
                    if ("quit".equals(event.kind())) {
                        throw new UserQuitException();
                    }
                    return event.value();
                }
            }
        };
    }

    /**
     * 计算断线后的剩余重连毫秒数。
     *
     * @param disconnectedAt 断线时间
     * @return 剩余毫秒
     */
    private long remainingMillis(Instant disconnectedAt) {
        Duration timeout = properties.getInterview().getReconnectTimeout();
        return timeout.toMillis() - Duration.between(disconnectedAt, Instant.now()).toMillis();
    }

    /**
     * 更新会话状态，供断线超时和异常闭合使用。
     *
     * @param interviewId 面试 ID
     * @param status 状态
     */
    private void markStatus(Long interviewId, String status) {
        InterviewSession session = sessionMapper.selectById(interviewId);
        if (session == null) {
            return;
        }
        session.setStatus(status);
        session.setErrorCode(status);
        session.setFinishedAt(java.time.LocalDateTime.now());
        sessionMapper.updateById(session);
    }

    /**
     * 发送统一错误消息。
     *
     * @param runtime 运行状态
     * @param message 中文错误
     */
    private void sendError(RuntimeState runtime, String message) {
        if (runtime.connection != null) {
            send(runtime.connection, ServerMsg.builder().type("error").message(message)
                    .interviewId(runtime.interviewId).build());
        }
    }

    /**
     * 序列化并同步发送消息，避免多个异步事件交叉写入同一连接。
     *
     * @param session WebSocket 会话
     * @param message 服务端消息
     */
    private void send(WebSocketSession session, ServerMsg message) {
        try {
            if (session.isOpen()) {
                synchronized (session) {
                    session.sendMessage(new TextMessage(objectMapper.writeValueAsString(message)));
                }
            }
        } catch (Exception exception) {
            log.warn("[WS] 消息发送失败: {}", exception.getMessage());
        }
    }

    /**
     * 从握手查询参数读取 ticket，不接受长期 token 作为身份来源。
     *
     * @param session WebSocket 会话
     * @return 一次性票据
     */
    private String ticket(WebSocketSession session) {
        String query = session.getUri() == null ? null : session.getUri().getQuery();
        if (query == null) {
            return "";
        }
        for (String parameter : query.split("&")) {
            if (parameter.startsWith("ticket=")) {
                return URLDecoder.decode(parameter.substring(7), StandardCharsets.UTF_8);
            }
        }
        return "";
    }

    /**
     * 单进程面试运行状态，保存连接、回答队列、当前问题和断线时间。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private static final class RuntimeState {
        private final Long interviewId;
        private final Long userId;
        private final LinkedBlockingQueue<AnswerEvent> events = new LinkedBlockingQueue<>();
        private volatile WebSocketSession connection;
        private volatile String connectionId;
        private volatile String disconnectedConnectionId;
        private volatile Instant disconnectedAt;
        private volatile boolean running;
        private volatile boolean finished;
        private volatile Future<?> future;
        private volatile boolean waitingForAnswer;
        private volatile boolean answerPending;
        private volatile String lastQuestion;
        private volatile int lastQuestionNumber;

        /**
         * 创建指定用户与面试的运行状态。
         *
         * @param interviewId 面试 ID
         * @param userId 用户 ID
         */
        private RuntimeState(Long interviewId, Long userId) {
            this.interviewId = interviewId;
            this.userId = userId;
        }
    }

    /**
     * 连接事件，区分回答、退出和断线唤醒。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private record AnswerEvent(String kind, String value, String connectionId) {
    }
}
