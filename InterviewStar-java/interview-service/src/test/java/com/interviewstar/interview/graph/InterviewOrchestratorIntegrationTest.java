package com.interviewstar.interview.graph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

import com.interviewstar.interview.common.exception.BusinessException;
import com.interviewstar.interview.model.AnswerScore;
import com.interviewstar.interview.model.InterviewQuestion;
import com.interviewstar.interview.model.dto.questions.QuestionDTO;
import com.interviewstar.interview.service.questions.InterviewQuestionCatalog;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 面试编排集成测试，使用真实 StateGraph、H2 和复制后的 Agent 验证快照、追问、降级与终止。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@SpringBootTest
@ActiveProfiles("test")
class InterviewOrchestratorIntegrationTest {

    @Autowired
    private InterviewOrchestrator orchestrator;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private ChatModel chatModel;
    @MockitoBean
    private InterviewQuestionCatalog questionCatalog;

    private long userId;
    private long sourceQuestionId;
    private long interviewId;
    private final List<String> stages = new ArrayList<>();
    private final List<String> questions = new ArrayList<>();
    private final List<AnswerScore> scores = new ArrayList<>();
    private final List<String> reports = new ArrayList<>();
    private final List<String> reviewPlans = new ArrayList<>();
    private int directionCount = 1;

    /**
     * 创建用户、官方题库、来源题目和 INIT 会话，并准备确定性的清理状态。
     */
    @BeforeEach
    void setUp() {
        cleanDatabase();
        reset(chatModel, questionCatalog);
        stages.clear();
        questions.clear();
        scores.clear();
        reports.clear();
        reviewPlans.clear();
        directionCount = 1;

        userId = insertUser("orchestrator_user");
        sourceQuestionId = insertOfficialQuestion();
        interviewId = insertSession(userId);
        stubModel(false);
        stubRetrieval(false);
    }

    /**
     * 验证完整面试链路的快照先于展示、条件追问、评分落库、报告生成和题库编辑后快照稳定。
     */
    @Test
    void fullFlowPersistsSnapshotsBeforeDisplayAndSurvivesQuestionEdits() {
        directionCount = 2;
        RecordingCallbacks callbacks = new RecordingCallbacks(
                List.of("基础回答", "追问回答", "项目回答"), false);

        orchestrator.run(interviewId, callbacks);

        assertThat(questions).hasSize(4);
        assertThat(scores).hasSize(3);
        assertThat(reports).hasSize(1);
        assertThat(reviewPlans).hasSize(1);
        assertThat(status()).isEqualTo("COMPLETED");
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
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM interview_report", Integer.class)).isEqualTo(1);

        jdbcTemplate.update("UPDATE question SET content = '编辑后题目', answer = '编辑后答案' WHERE id = ?",
                sourceQuestionId);
        assertThat(snapshots().get(0).getQuestionSnapshot()).contains("原始题库题");
        assertThat(snapshots().get(0).getReferenceSnapshot()).isEqualTo("原始参考答案");
    }

    /**
     * 验证未回答即主动退出时保留待回答快照，但不生成评分或虚构报告。
     */
    @Test
    void quitBeforeAnswerTerminatesWithoutReport() {
        stubRetrievalFailure();
        RecordingCallbacks callbacks = new RecordingCallbacks(List.of(), true);

        orchestrator.run(interviewId, callbacks);

        assertThat(status()).isEqualTo("TERMINATED");
        List<InterviewQuestion> snapshots = snapshots();
        assertThat(snapshots).hasSize(1);
        assertThat(snapshots.get(0).getScoreStatus()).isEqualTo("PENDING");
        assertThat(snapshots.get(0).getScore()).isNull();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM interview_report", Integer.class)).isZero();
        assertThat(stages).contains("terminated");
    }

    /**
     * 验证评分重试失败时保存 FAILED 和空分数，不使用默认 50 分，也不生成报告。
     */
    @Test
    void scoreFailurePersistsFailedStatusWithoutFabricatedScore() {
        stubRetrievalFailure();
        stubModel(true);
        RecordingCallbacks callbacks = new RecordingCallbacks(List.of("回答"), false);

        orchestrator.run(interviewId, callbacks);

        InterviewQuestion snapshot = snapshots().get(0);
        assertThat(snapshot.getScoreStatus()).isEqualTo("FAILED");
        assertThat(snapshot.getScore()).isNull();
        assertThat(snapshot.getFeedback()).contains("评分失败");
        assertThat(stages).contains("score_failed");
        assertThat(status()).isEqualTo("FAILED");
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM interview_report", Integer.class)).isZero();
    }

    /**
     * 验证 RAG 调用失败时明确标记降级并交由 LLM 出题，不伪称题库原题。
     */
    @Test
    void ragFailureUsesExplicitLlmFallback() {
        stubRetrievalFailure();
        RecordingCallbacks callbacks = new RecordingCallbacks(List.of("回答"), false);

        orchestrator.run(interviewId, callbacks);

        assertThat(stages).contains("rag_degraded");
        InterviewQuestion snapshot = snapshots().get(0);
        assertThat(snapshot.getSourceType()).isEqualTo("LLM");
        assertThat(snapshot.getSourceQuestionId()).isNull();
    }

    /**
     * 验证非 INIT 会话不能直接重跑，避免重复模型成本和快照唯一键冲突。
     */
    @Test
    void evaluatingSessionCannotBeRunAgain() {
        jdbcTemplate.update("UPDATE interview_session SET status = 'EVALUATING' WHERE id = ?", interviewId);

        assertThatThrownBy(() -> orchestrator.run(interviewId, new RecordingCallbacks(List.of(), true)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("INIT");
        assertThat(status()).isEqualTo("EVALUATING");
        assertThat(snapshots()).isEmpty();
    }

    /**
     * 配置 RAG 返回原题或明确失败。
     *
     * @param fail 是否抛出异常
     */
    private void stubRetrieval(boolean fail) {
        if (fail) {
            stubRetrievalFailure();
            return;
        }
        QuestionDTO dto = new QuestionDTO();
        dto.setId(sourceQuestionId);
        dto.setContent("原始题库题");
        dto.setAnswer("原始参考答案");
        dto.setSkills(List.of("Java"));
        dto.setBankIds(List.of(currentBankId()));
        when(questionCatalog.retrieve(anyLong(), anyList(), anyString(), anyInt())).thenReturn(List.of(dto));
    }

    /**
     * 配置 RAG 检索失败。
     */
    private void stubRetrievalFailure() {
        when(questionCatalog.retrieve(anyLong(), anyList(), anyString(), anyInt()))
                .thenThrow(new BusinessException(com.interviewstar.interview.common.exception.ErrorCode.OPERATION_ERROR,
                        "RAG检索不可用"));
    }

    /**
     * 配置真实 Agent 的确定性模型输出。
     *
     * @param scoreFailure 是否让评分始终返回畸形 JSON
     */
    private void stubModel(boolean scoreFailure) {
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
                List<String> directions = new ArrayList<>();
                for (int index = 0; index < directionCount; index++) {
                    String type = directionCount > 1 && index == directionCount - 1 ? "experience" : "basic";
                    directions.add("{\"topic\":\"方向" + index + "\",\"type\":\"" + type + "\","
                            + "\"difficulty\":\"medium\",\"search_query\":\"Java\",\"skills\":[\"Java\"]}");
                }
                return text("{\"directions\":[" + String.join(",", directions) + "]}");
            }
            if (prompt.contains("面试出题专家")) {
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
                        + "\"study_plan\":[{\"topic\":\"并发\",\"objective\":\"掌握\","
                        + "\"actions\":[\"复习\"],\"time_estimate\":\"1天\"}],\"resources\":[]}");
            }
            if (prompt.contains("请以面试官的身份直接提出")) {
                return text(prompt.contains("原始题库题") ? "原始题库题" : "LLM 基础题");
            }
            throw new AssertionError("未识别的模型 Prompt: " + prompt.substring(0, Math.min(80, prompt.length())));
        });
    }

    /**
     * 创建文本 ChatResponse。
     *
     * @param value 文本
     * @return 模型响应
     */
    private ChatResponse text(String value) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(value))));
    }

    /**
     * 查询当前会话的全部题目快照。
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
        return jdbcTemplate.queryForObject(
                "SELECT status FROM interview_session WHERE id = ?", String.class, interviewId);
    }

    /**
     * 查询当前题库 ID。
     *
     * @return 题库 ID
     */
    private long currentBankId() {
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM question_bank", Long.class);
    }

    /**
     * 插入用户。
     *
     * @param account 账号
     * @return 用户 ID
     */
    private long insertUser(String account) {
        jdbcTemplate.update("INSERT INTO users(username,password_hash,role,status) VALUES (?, 'hash', 'USER', 'ENABLED')",
                account);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM users", Long.class);
    }

    /**
     * 插入官方题库、来源题目与关系。
     *
     * @return 题目 ID
     */
    private long insertOfficialQuestion() {
        jdbcTemplate.update("INSERT INTO question_bank(title,owner_type,visibility,status) "
                + "VALUES ('Official', 'SYSTEM', 'PUBLIC', 'READY')");
        long bankId = currentBankId();
        jdbcTemplate.update("INSERT INTO question(title,content,answer,tags_json,skills_json,question_type,"
                        + "difficulty,owner_type,content_hash,source_type) "
                        + "VALUES ('原始题库题','原始题库题','原始参考答案','[]','[\"Java\"]',"
                        + "'BASIC','MEDIUM','SYSTEM',?,'ADMIN')",
                "a".repeat(64));
        long questionId = jdbcTemplate.queryForObject("SELECT MAX(id) FROM question", Long.class);
        jdbcTemplate.update("INSERT INTO question_bank_question(question_bank_id,question_id) VALUES (?, ?)",
                bankId, questionId);
        return questionId;
    }

    /**
     * 插入 INIT 状态面试会话。
     *
     * @param ownerId 用户 ID
     * @return 面试 ID
     */
    private long insertSession(long ownerId) {
        long bankId = currentBankId();
        jdbcTemplate.update("INSERT INTO interview_session(user_id,jd_text,resume_text,status,"
                        + "selected_bank_ids_json,model_name,prompt_version,retention_expires_at) "
                        + "VALUES (?, 'Java 后端 JD', 'Java 项目简历', 'INIT', ?, 'qwen-plus', 'interview-v1', ?)",
                ownerId, "[" + bankId + "]", LocalDateTime.now().plusDays(180));
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM interview_session", Long.class);
    }

    /**
     * 清理当前测试使用的全部表。
     */
    private void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM interview_quota_usage");
        jdbcTemplate.update("DELETE FROM user_weak_point");
        jdbcTemplate.update("DELETE FROM interview_question");
        jdbcTemplate.update("DELETE FROM interview_report");
        jdbcTemplate.update("DELETE FROM interview_session");
        jdbcTemplate.update("DELETE FROM question_bank_question");
        jdbcTemplate.update("DELETE FROM question");
        jdbcTemplate.update("DELETE FROM question_bank");
        jdbcTemplate.update("DELETE FROM users");
    }

    /**
     * 测试用面试回调，记录事件并验证每次展示前快照已入库。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private final class RecordingCallbacks implements InterviewCallbacks {

        private final Queue<String> answers = new ArrayDeque<>();
        private final boolean quitWhenExhausted;

        /**
         * 创建按队列依次回答的回调。
         *
         * @param preparedAnswers 预置回答
         * @param quitWhenExhausted 队列耗尽时是否模拟主动退出
         */
        private RecordingCallbacks(List<String> preparedAnswers, boolean quitWhenExhausted) {
            answers.addAll(preparedAnswers);
            this.quitWhenExhausted = quitWhenExhausted;
        }

        /**
         * 记录阶段变化。
         *
         * @param stage 阶段
         * @param msg 消息
         */
        @Override
        public void onStageChange(String stage, String msg) {
            stages.add(stage);
        }

        /**
         * 验证快照已先于题目展示落库并记录题目内容。
         *
         * @param questionNum 题号
         * @param content 展示内容
         */
        @Override
        public void onQuestion(int questionNum, String content) {
            if (questionNum > 0) {
                assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM interview_question WHERE interview_id = ? AND question_no <= ?",
                        Integer.class, interviewId, questionNum)).isGreaterThanOrEqualTo(questionNum);
            }
            questions.add(questionNum == 0 ? "[巩固]" + content : content);
        }

        /**
         * 记录真实评分。
         *
         * @param score 评分
         */
        @Override
        public void onScore(AnswerScore score) {
            scores.add(score);
        }

        /**
         * 记录报告文本。
         *
         * @param report 报告
         */
        @Override
        public void onReport(String report) {
            reports.add(report);
        }

        /**
         * 记录复习计划文本。
         *
         * @param plan 复习计划
         */
        @Override
        public void onReviewPlan(String plan) {
            reviewPlans.add(plan);
        }

        /**
         * 返回下一条预置回答，队列耗尽时主动退出。
         *
         * @return 用户回答
         */
        @Override
        public String getUserAnswer() throws UserQuitException {
            String answer = answers.poll();
            if (answer == null && quitWhenExhausted) {
                throw new UserQuitException();
            }
            if (answer == null) {
                throw new IllegalStateException("测试回答队列已耗尽");
            }
            return answer;
        }
    }
}
