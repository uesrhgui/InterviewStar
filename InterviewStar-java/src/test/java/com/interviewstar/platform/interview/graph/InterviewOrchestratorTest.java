package com.interviewstar.platform.interview.graph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

import com.interviewstar.platform.interview.model.InterviewCreateRequest;
import com.interviewstar.platform.interview.model.InterviewQuestion;
import com.interviewstar.platform.interview.service.InterviewService;
import com.interviewstar.platform.model.dto.questions.QuestionDTO;
import com.interviewstar.platform.rag.HybridQuestionRetriever;
import com.interviewstar.platform.rag.RetrievedQuestion;
import io.milvus.v2.client.MilvusClientV2;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * 面试编排集成测试，使用真实 StateGraph、MySQL、旧 Agent 和模拟模型验证快照、追问、降级与终止。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Testcontainers
@SpringBootTest
@ActiveProfiles("test")
class InterviewOrchestratorTest {

    private static final String TEST_SECRET = "test-only-secret-with-at-least-32-characters";
    private static final String CALLBACKS = "com.interviewstar.platform.interview.graph.InterviewCallbacks";
    private static final String ORCHESTRATOR = "com.interviewstar.platform.interview.graph.InterviewOrchestrator";
    private static final String USER_QUIT = "com.interviewstar.platform.interview.graph.UserQuitException";

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("interviewstar")
            .withUsername("test")
            .withPassword("test")
            .withCommand("mysqld --log-bin-trust-function-creators=1");

    /**
     * 注册独立测试基础设施。
     *
     * @param registry 动态属性注册器
     */
    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.datasource.driver-class-name", MYSQL::getDriverClassName);
        registry.add("spring.flyway.enabled", () -> true);
        registry.add("spring.data.redis.host", () -> "localhost");
        registry.add("spring.data.redis.port", () -> 6379);
        registry.add("spring.data.redis.database", () -> 15);
        registry.add("platform.jwt.secret", () -> TEST_SECRET);
    }

    @Autowired
    private ApplicationContext applicationContext;
    @Autowired
    private InterviewService interviewService;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private ChatModel chatModel;
    @MockitoBean
    private HybridQuestionRetriever hybridRetriever;
    @MockitoBean
    private MilvusClientV2 milvusClient;

    private Object orchestrator;
    private long sourceQuestionId;
    private long interviewId;
    private List<String> stages;
    private List<String> questions;
    private List<Object> scores;
    private List<String> reports;
    private List<String> reviewPlans;
    private final List<String> assemblyPrompts = new ArrayList<>();
    private int directionCount = 1;

    /**
     * 创建真实数据库题目和会话，并准备确定性的模型与检索行为。
     */
    @BeforeEach
    void setUp() {
        cleanDatabase();
        required(ORCHESTRATOR);
        required(CALLBACKS);
        reset(chatModel, hybridRetriever);
        stages = new ArrayList<>();
        questions = new ArrayList<>();
        scores = new ArrayList<>();
        reports = new ArrayList<>();
        reviewPlans = new ArrayList<>();
        assemblyPrompts.clear();
        directionCount = 1;
        long userId = insertUser("orchestrator_user");
        sourceQuestionId = insertOfficialQuestion();
        InterviewCreateRequest request = new InterviewCreateRequest();
        request.setJd("Java 后端 JD");
        request.setResume("Java 项目简历");
        request.setSelectedBankIds(List.of(currentBankId()));
        interviewId = interviewService.create(userId, request);
        orchestrator = applicationContext.getBean(required(ORCHESTRATOR));
        stubModel(true, false);
        stubRetrieval(false);
    }

    /**
     * 验证完整面试链路的快照先于展示、条件追问、评分落库和题库编辑后历史不变。
     */
    @Test
    void fullFlowPersistsSnapshotsBeforeDisplayAndSurvivesBankEdits() throws Exception {
        Object callbacks = callbacks(new ArrayDeque<>(List.of("基础回答", "追问回答", "项目回答")), false);

        run(callbacks);

        assertThat(questions.stream().filter(question -> !question.startsWith("[巩固]"))).hasSize(3);
        assertThat(scores).hasSize(3);
        List<InterviewQuestion> snapshots = snapshots();
        assertThat(snapshots).hasSize(2);
        InterviewQuestion basic = snapshots.get(0);
        assertThat(basic.getSourceType()).isEqualTo("BANK");
        assertThat(basic.getSourceQuestionId()).isEqualTo(sourceQuestionId);
        assertThat(basic.getQuestionSnapshot()).contains("原始题库题");
        assertThat(basic.getReferenceSnapshot()).isEqualTo("原始参考答案");
        assertThat(basic.getUserAnswer()).isEqualTo("基础回答");
        assertThat(basic.getScore()).isEqualByComparingTo(BigDecimal.valueOf(50));
        assertThat(basic.getScoreStatus()).isEqualTo("SCORED");
        assertThat(basic.getFollowUpAnswer()).isEqualTo("追问回答");
        assertThat(basic.getFollowUpScore()).isEqualByComparingTo(BigDecimal.valueOf(50));
        assertThat(snapshots.get(1).getSourceType()).isEqualTo("LLM");
        assertThat(snapshots.get(1).getSourceQuestionId()).isNull();
        assertThat(status()).isEqualTo("COMPLETED");
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM interview_report", Integer.class)).isEqualTo(1);
        assertThat(reports).hasSize(1);
        assertThat(reviewPlans).hasSize(1);

        jdbcTemplate.update("UPDATE question SET content = '编辑后题目', answer = '编辑后答案' WHERE id = ?", sourceQuestionId);
        assertThat(snapshots().get(0).getQuestionSnapshot()).contains("原始题库题");
        assertThat(snapshots().get(0).getReferenceSnapshot()).isEqualTo("原始参考答案");
    }

    /**
     * 验证未回答即终止时保留待回答快照，但不生成评分或虚构报告。
     */
    @Test
    void quitBeforeAnswerTerminatesWithoutScoreOrReport() throws Exception {
        run(callbacks(new ArrayDeque<>(), true));

        assertThat(status()).isEqualTo("TERMINATED");
        List<InterviewQuestion> snapshots = snapshots();
        assertThat(snapshots).hasSize(1);
        assertThat(snapshots.get(0).getScoreStatus()).isEqualTo("PENDING");
        assertThat(snapshots.get(0).getScore()).isNull();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM interview_report", Integer.class)).isZero();
        assertThat(stages).contains("terminated", "completed");
    }

    /**
     * 验证评分重试失败后保存 FAILED 和空分数，并发送可识别降级事件。
     */
    @Test
    void scoreFailurePersistsFailedStatusWithoutFabricatedScore() throws Exception {
        stubModel(false, true);
        run(callbacks(new ArrayDeque<>(List.of("回答")), false));

        InterviewQuestion snapshot = snapshots().get(0);
        assertThat(snapshot.getScoreStatus()).isEqualTo("FAILED");
        assertThat(snapshot.getScore()).isNull();
        assertThat(snapshot.getFeedback()).contains("评分失败");
        assertThat(stages).contains("score_failed");
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM interview_report", Integer.class)).isZero();
    }

    /**
     * 验证答完一题后提前退出仍只基于已完成问答生成一份报告，不补造后续题目。
     */
    @Test
    void earlyTerminationGeneratesReportOnlyFromCompletedAnswers() throws Exception {
        run(callbacks(new ArrayDeque<>(List.of("良好回答")), true));

        assertThat(status()).isEqualTo("TERMINATED");
        assertThat(snapshots()).hasSize(2);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM interview_report", Integer.class)).isEqualTo(1);
        assertThat(reports).hasSize(1);
        assertThat(reviewPlans).hasSize(1);
    }

    /**
     * 验证 31 个未匹配方向按每批 5 个调用 Phase 2，且不把全部方向塞进一次请求。
     */
    @Test
    void assemblesLargeDirectionPlanInBatchesOfFive() throws Exception {
        stubModel(false, false);
        directionCount = 31;
        when(hybridRetriever.retrieve(anyLong(), anyList(), any(), anyInt())).thenReturn(List.of());
        run(callbacks(new ArrayDeque<>(), true));

        assertThat(assemblyPrompts).hasSize(7);
        List<Integer> counts = assemblyPrompts.stream()
                .map(prompt -> occurrences(prompt, "### 方向")).toList();
        assertThat(counts).containsExactly(5, 5, 5, 5, 5, 5, 1);
    }

    /**
     * 统计 Prompt 中方向标题数量。
     *
     * @param text Prompt 文本
     * @param token 待统计标记
     * @return 出现次数
     */
    private int occurrences(String text, String token) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(token, index)) >= 0) {
            count++;
            index += token.length();
        }
        return count;
    }

    /**
     * 验证非 INIT 会话不能直接重跑，避免重复模型成本和快照唯一键冲突。
     */
    @Test
    void evaluatingSessionCannotBeRunAgain() throws Exception {
        jdbcTemplate.update("UPDATE interview_session SET status = 'EVALUATING' WHERE id = ?", interviewId);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> run(callbacks(new ArrayDeque<>(), true)))
                .isInstanceOf(com.interviewstar.platform.common.exception.BusinessException.class)
                .hasMessageContaining("INIT");

        assertThat(status()).isEqualTo("EVALUATING");
        assertThat(snapshots()).isEmpty();
    }

    /**
     * 验证 RAG 故障时明确标记降级并交由 LLM 出题，不伪称题库原题。
     */
    @Test
    void ragFailureUsesExplicitLlmFallback() throws Exception {
        stubModel(false, false);
        stubRetrieval(true);
        run(callbacks(new ArrayDeque<>(List.of("回答")), false));

        assertThat(stages).contains("rag_degraded");
        InterviewQuestion snapshot = snapshots().get(0);
        assertThat(snapshot.getSourceType()).isEqualTo("LLM");
        assertThat(snapshot.getSourceQuestionId()).isNull();
    }

    /**
     * 调用真实编排入口。
     *
     * @param callbacks 动态回调
     * @throws Exception 调用失败时抛出
     */
    private void run(Object callbacks) throws Exception {
        try {
            orchestrator.getClass().getMethod("run", Long.class, required(CALLBACKS))
                    .invoke(orchestrator, interviewId, callbacks);
        } catch (InvocationTargetException exception) {
            if (exception.getCause() instanceof Exception cause) {
                throw cause;
            }
            if (exception.getCause() instanceof Error error) {
                throw error;
            }
            throw exception;
        }
    }

    /**
     * 创建保留旧回调协议的动态代理，并验证题目展示前快照已经存在。
     *
     * @param answers 依次用户回答
     * @param quit 是否未答即退出
     * @return 回调代理
     */
    private Object callbacks(Queue<String> answers, boolean quit) {
        Class<?> type = required(CALLBACKS);
        InvocationHandler handler = (proxy, method, arguments) -> switch (method.getName()) {
            case "onStageChange" -> {
                stages.add((String) arguments[0]);
                yield null;
            }
            case "onQuestion" -> {
                int number = (Integer) arguments[0];
                String content = (String) arguments[1];
                if (number > 0) {
                    assertThat(jdbcTemplate.queryForObject(
                            "SELECT COUNT(*) FROM interview_question WHERE interview_id = ? AND question_no <= ?",
                            Integer.class, interviewId, number)).isGreaterThanOrEqualTo(number);
                }
                questions.add(number == 0 ? "[巩固]" + content : content);
                yield null;
            }
            case "onScore" -> {
                scores.add(arguments[0]);
                yield null;
            }
            case "getUserAnswer" -> {
                if (quit && answers.isEmpty()) {
                    throw (Throwable) required(USER_QUIT).getConstructor().newInstance();
                }
                yield answers.remove();
            }
            case "onReport" -> {
                reports.add((String) arguments[0]);
                yield null;
            }
            case "onReviewPlan" -> {
                reviewPlans.add((String) arguments[0]);
                yield null;
            }
            default -> throw new UnsupportedOperationException(method.getName());
        };
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler);
    }

    /**
     * 配置真实 Agent 共用的确定性 ChatModel 响应。
     *
     * @param includeExperience 是否增加经历题方向
     * @param scoreFailure 是否让评分始终返回畸形 JSON
     */
    private void stubModel(boolean includeExperience, boolean scoreFailure) {
        when(chatModel.call(any(Prompt.class))).thenAnswer(invocation -> {
            String prompt = invocation.getArgument(0, Prompt.class).getContents();
            if (prompt.contains("JD（职位描述）分析专家")) {
                return text("{\"position\":\"Java 后端\",\"required_skills\":[{\"name\":\"Java\"}],"
                        + "\"preferred_skills\":[],\"experience_level\":\"mid\",\"key_topics\":[\"Java\"]}");
            }
            if (prompt.contains("简历匹配分析专家")) {
                return text("{\"overall_score\":80,\"skill_match\":[],\"strengths\":[],"
                        + "\"weaknesses\":[],\"focus_areas\":[\"Java\"],\"resume_gaps\":[]}");
            }
            if (prompt.contains("面试出题规划专家")) {
                directionCount = includeExperience ? 2 : directionCount;
                List<String> directions = new ArrayList<>();
                for (int index = 0; index < directionCount; index++) {
                    String type = includeExperience && index == directionCount - 1 ? "experience" : "basic";
                    directions.add("{\"topic\":\"方向" + index + "\",\"type\":\"" + type + "\","
                            + "\"difficulty\":\"medium\",\"search_query\":\"Java\",\"skills\":[\"Java\"]}");
                }
                return text("{\"directions\":[" + String.join(",", directions) + "]}");
            }
            if (prompt.contains("面试出题专家")) {
                assemblyPrompts.add(prompt);
                boolean basic = prompt.contains("- 类型: basic");
                String type = basic ? "basic" : "experience";
                String content = basic ? "LLM 基础题" : "项目经历题";
                return text("{\"questions\":[{\"id\":\"q1\",\"content\":\"" + content + "\",\"type\":\"" + type
                        + "\",\"difficulty\":\"medium\",\"skills\":[\"Java\"],\"follow_ups\":[],"
                        + "\"reference\":\"LLM 参考\",\"source\":\"llm\"}]}");
            }
            if (prompt.contains("引导性的追问")) {
                return text("追问内容");
            }
            if (prompt.contains("更新候选人画像")) {
                return text("候选人画像");
            }
            if (prompt.contains("技术面试评分专家")) {
                if (scoreFailure) {
                    return text("not-json");
                }
                if (prompt.contains("基础回答") || prompt.contains("追问回答")) {
                    return text("{\"score\":50,\"feedback\":\"需要补充\",\"key_points_hit\":[],"
                            + "\"key_points_missed\":[\"细节\"],\"should_follow_up\":true}");
                }
                return text("{\"score\":85,\"feedback\":\"良好\",\"key_points_hit\":[\"Java\"],"
                        + "\"key_points_missed\":[],\"should_follow_up\":false}");
            }
            if (prompt.contains("面试评估专家")) {
                return text("{\"overall_score\":75,\"overall_level\":\"B\","
                        + "\"dimension_score\":{\"基础知识\":80},\"strengths\":[\"基础\"],"
                        + "\"weaknesses\":[\"并发\"],\"detailed_review\":[],\"summary\":\"整体良好\"}");
            }
            if (prompt.contains("技术学习路径规划专家") || prompt.contains("个性化复习计划")) {
                return text("{\"weak_areas\":[{\"topic\":\"并发\",\"score\":50,\"priority\":\"high\"}],"
                        + "\"study_plan\":[{\"topic\":\"并发\",\"objective\":\"掌握\",\"actions\":[\"复习\"],\"time_estimate\":\"1天\"}],"
                        + "\"resources\":[]}");
            }
            if (prompt.contains("请以面试官的身份直接提出")) {
                if (prompt.contains("原始题库题")) {
                    return text("原始题库题");
                }
                return text(prompt.contains("项目经历题") ? "项目经历题" : "LLM 基础题");
            }
            throw new AssertionError("未识别的模型 Prompt: " + prompt.substring(0, Math.min(80, prompt.length())));
        });
    }

    /**
     * 配置混合检索返回题库题或明确故障。
     *
     * @param fail 是否失败
     */
    private void stubRetrieval(boolean fail) {
        if (fail) {
            when(hybridRetriever.retrieve(anyLong(), anyList(), any(), anyInt()))
                    .thenThrow(new IllegalStateException("RAG 不可用"));
            return;
        }
        QuestionDTO dto = new QuestionDTO();
        dto.setId(sourceQuestionId);
        dto.setContent("原始题库题");
        dto.setAnswer("原始参考答案");
        dto.setBankIds(List.of(currentBankId()));
        when(hybridRetriever.retrieve(anyLong(), anyList(), any(), anyInt()))
                .thenReturn(List.of(RetrievedQuestion.builder().question(dto).score(1F).build()));
    }

    /**
     * 创建模型文本响应。
     *
     * @param value 文本
     * @return ChatResponse
     */
    private ChatResponse text(String value) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(value))));
    }

    /**
     * 查询当前会话快照。
     *
     * @return 快照列表
     */
    private List<InterviewQuestion> snapshots() {
        return jdbcTemplate.query("SELECT * FROM interview_question WHERE interview_id = ? ORDER BY question_no",
                (result, row) -> {
                    InterviewQuestion question = new InterviewQuestion();
                    question.setId(result.getLong("id"));
                    question.setInterviewId(result.getLong("interview_id"));
                    question.setQuestionNo(result.getInt("question_no"));
                    long source = result.getLong("source_question_id");
                    question.setSourceQuestionId(result.wasNull() ? null : source);
                    question.setSourceType(result.getString("source_type"));
                    question.setQuestionSnapshot(result.getString("question_snapshot"));
                    question.setReferenceSnapshot(result.getString("reference_snapshot"));
                    question.setUserAnswer(result.getString("user_answer"));
                    question.setScore(result.getBigDecimal("score"));
                    question.setScoreStatus(result.getString("score_status"));
                    question.setFeedback(result.getString("feedback"));
                    question.setFollowUpQuestion(result.getString("follow_up_question"));
                    question.setFollowUpAnswer(result.getString("follow_up_answer"));
                    question.setFollowUpScore(result.getBigDecimal("follow_up_score"));
                    return question;
                }, interviewId);
    }

    /**
     * 查询当前会话状态。
     *
     * @return 状态
     */
    private String status() {
        return jdbcTemplate.queryForObject("SELECT status FROM interview_session WHERE id = ?", String.class, interviewId);
    }

    /**
     * 查询当前官方题库 ID。
     *
     * @return 题库 ID
     */
    private long currentBankId() {
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM question_bank", Long.class);
    }

    /**
     * 插入有效用户。
     *
     * @param account 账号
     * @return 用户 ID
     */
    private long insertUser(String account) {
        jdbcTemplate.update("INSERT INTO users(username, password_hash, role, status) VALUES (?, 'hash', 'USER', 'ENABLED')",
                account);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM users", Long.class);
    }

    /**
     * 插入官方 READY 题库、原始题目和关系。
     *
     * @return 题目 ID
     */
    private long insertOfficialQuestion() {
        jdbcTemplate.update("INSERT INTO question_bank(title, owner_type, visibility, status) "
                + "VALUES ('Official', 'SYSTEM', 'PUBLIC', 'READY')");
        long bankId = currentBankId();
        jdbcTemplate.update("INSERT INTO question(title, content, answer, tags_json, skills_json, question_type, "
                + "difficulty, owner_type, content_hash, source_type) VALUES ('原始题库题', '原始题库题', "
                + "'原始参考答案', '[]', '[\"Java\"]', 'BASIC', 'MEDIUM', 'SYSTEM', ?, 'ADMIN')", "a".repeat(64));
        long questionId = jdbcTemplate.queryForObject("SELECT MAX(id) FROM question", Long.class);
        jdbcTemplate.update("INSERT INTO question_bank_question(question_bank_id, question_id) VALUES (?, ?)",
                bankId, questionId);
        return questionId;
    }

    /**
     * 按外键顺序清理测试数据。
     */
    private void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM interview_question");
        jdbcTemplate.update("DELETE FROM interview_report");
        jdbcTemplate.update("DELETE FROM interview_session");
        jdbcTemplate.update("DELETE FROM user_weak_point");
        jdbcTemplate.update("DELETE FROM question_index_outbox");
        jdbcTemplate.update("DELETE FROM question_bank_question");
        jdbcTemplate.update("DELETE FROM question_import_task");
        jdbcTemplate.update("DELETE FROM question");
        jdbcTemplate.update("DELETE FROM question_bank");
        jdbcTemplate.update("DELETE FROM membership_order");
        jdbcTemplate.update("DELETE FROM interview_quota_usage");
        jdbcTemplate.update("DELETE FROM users");
    }

    /**
     * 加载必须存在的生产类型。
     *
     * @param name 完整类名
     * @return 类型
     */
    private Class<?> required(String name) {
        try {
            return Class.forName(name);
        } catch (ClassNotFoundException exception) {
            return Assertions.fail("缺少待实现的编排类型: " + name, exception);
        }
    }
}
