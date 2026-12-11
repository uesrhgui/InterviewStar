package com.interviewstar.platform.interview.graph;

import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.KeyStrategy;
import com.alibaba.cloud.ai.graph.KeyStrategyFactory;
import com.alibaba.cloud.ai.graph.StateGraph;
import com.alibaba.cloud.ai.graph.state.strategy.ReplaceStrategy;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.interviewstar.platform.common.exception.BusinessException;
import com.interviewstar.platform.common.exception.ErrorCode;
import com.interviewstar.platform.interview.agent.Evaluator;
import com.interviewstar.platform.interview.agent.Interviewer;
import com.interviewstar.platform.interview.agent.JDAnalyzer;
import com.interviewstar.platform.interview.agent.QuestionPlanner;
import com.interviewstar.platform.interview.agent.ResumeMatcher;
import com.interviewstar.platform.interview.agent.ReviewPlanner;
import com.interviewstar.platform.interview.agent.ScoreEvaluationException;
import com.interviewstar.platform.interview.model.AnswerScore;
import com.interviewstar.platform.interview.model.EvaluationReport;
import com.interviewstar.platform.interview.model.InterviewQuestion;
import com.interviewstar.platform.interview.model.InterviewReport;
import com.interviewstar.platform.interview.model.InterviewSession;
import com.interviewstar.platform.interview.model.InterviewState;
import com.interviewstar.platform.interview.model.JDAnalysis;
import com.interviewstar.platform.interview.model.PlannedQuestion;
import com.interviewstar.platform.interview.model.QAPair;
import com.interviewstar.platform.interview.model.QuestionDirection;
import com.interviewstar.platform.interview.model.QuestionDirectionPlan;
import com.interviewstar.platform.interview.model.QuestionPlan;
import com.interviewstar.platform.interview.model.ReviewPlan;
import com.interviewstar.platform.interview.model.Resume;
import com.interviewstar.platform.interview.model.ResumeMatchResult;
import com.interviewstar.platform.mapper.interviews.InterviewQuestionMapper;
import com.interviewstar.platform.mapper.interviews.InterviewSessionMapper;
import com.interviewstar.platform.mapper.reports.InterviewReportMapper;
import com.interviewstar.platform.mapper.reports.UserWeakPointMapper;
import com.interviewstar.platform.service.reports.WeakPointService;
import com.interviewstar.platform.model.dto.questions.QuestionDTO;
import com.interviewstar.platform.model.entity.reports.UserWeakPoint;
import com.interviewstar.platform.rag.HybridQuestionRetriever;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import static com.alibaba.cloud.ai.graph.StateGraph.END;
import static com.alibaba.cloud.ai.graph.StateGraph.START;
import static com.alibaba.cloud.ai.graph.action.AsyncEdgeAction.edge_async;
import static com.alibaba.cloud.ai.graph.action.AsyncNodeAction.node_async;

/**
 * 面试 StateGraph 编排器，复用旧分析、规划、分阶段问答和低分巩固流程并持久化 MySQL 快照。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Slf4j
@Component
public class InterviewOrchestrator {

    private static final int ASSEMBLY_BATCH_SIZE = 5;

    private final JDAnalyzer jdAnalyzer;
    private final ResumeMatcher resumeMatcher;
    private final QuestionPlanner questionPlanner;
    private final Interviewer interviewer;
    private final Evaluator evaluator;
    private final ReviewPlanner reviewPlanner;
    private final HybridQuestionRetriever hybridRetriever;
    private final InterviewSessionMapper sessionMapper;
    private final InterviewQuestionMapper questionMapper;
    private final InterviewReportMapper reportMapper;
    private final UserWeakPointMapper weakPointMapper;
    private final WeakPointService weakPointService;
    private final ObjectMapper objectMapper;

    /**
     * 创建使用统一 Agent、RAG 和 MySQL 事实边界的面试编排器。
     *
     * @param jdAnalyzer JD 分析器
     * @param resumeMatcher 简历匹配器
     * @param questionPlanner 出题规划器
     * @param interviewer 面试官
     * @param evaluator 评估 Agent
     * @param reviewPlanner 复习计划 Agent
     * @param hybridRetriever 混合检索器
     * @param sessionMapper 会话 Mapper
     * @param questionMapper 快照 Mapper
     * @param reportMapper 报告 Mapper
     * @param weakPointMapper 薄弱点 Mapper
     * @param weakPointService 薄弱点写服务
     * @param objectMapper JSON 转换器
     */
    public InterviewOrchestrator(JDAnalyzer jdAnalyzer, ResumeMatcher resumeMatcher,
                                 QuestionPlanner questionPlanner, Interviewer interviewer,
                                 Evaluator evaluator, ReviewPlanner reviewPlanner,
                                 HybridQuestionRetriever hybridRetriever,
                                 InterviewSessionMapper sessionMapper, InterviewQuestionMapper questionMapper,
                                 InterviewReportMapper reportMapper, UserWeakPointMapper weakPointMapper,
                                 WeakPointService weakPointService, ObjectMapper objectMapper) {
        this.jdAnalyzer = jdAnalyzer;
        this.resumeMatcher = resumeMatcher;
        this.questionPlanner = questionPlanner;
        this.interviewer = interviewer;
        this.evaluator = evaluator;
        this.reviewPlanner = reviewPlanner;
        this.hybridRetriever = hybridRetriever;
        this.sessionMapper = sessionMapper;
        this.questionMapper = questionMapper;
        this.reportMapper = reportMapper;
        this.weakPointMapper = weakPointMapper;
        this.weakPointService = weakPointService;
        this.objectMapper = objectMapper;
    }

    /**
     * 运行当次面试，保持旧 StateGraph 节点顺序；Phase 7 正常问答后停在 EVALUATING，不生成报告。
     *
     * @param interviewId 面试 ID
     * @param callbacks 面试回调
     */
    public void run(Long interviewId, InterviewCallbacks callbacks) {
        InterviewSession session = sessionMapper.selectById(interviewId);
        if (session == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }
        if (!"INIT".equals(session.getStatus())) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "只有 INIT 状态的面试可以启动");
        }
        Ctx context = new Ctx(session, callbacks);
        try {
            session.setStatus("PLANNING");
            session.setErrorCode(null);
            sessionMapper.updateById(session);
            KeyStrategyFactory keyStrategyFactory = () -> {
                Map<String, KeyStrategy> keys = new HashMap<>();
                keys.put("_", new ReplaceStrategy());
                return keys;
            };
            StateGraph graph = new StateGraph(keyStrategyFactory)
                    .addNode("jd_analysis", node_async(state -> {
                        analyzeJD(context);
                        return Map.of();
                    }))
                    .addNode("resume_match", node_async(state -> {
                        matchResume(context);
                        return Map.of();
                    }))
                    .addNode("question_plan", node_async(state -> {
                        planQuestions(context);
                        return Map.of();
                    }))
                    .addNode("interview", node_async(state -> {
                        interview(context);
                        return Map.of();
                    }))
                    .addNode("weak_review", node_async(state -> {
                        reviewWeakQuestions(context);
                        return Map.of();
                    }))
                    .addNode("evaluation", node_async(state -> {
                        evaluate(context);
                        return Map.of();
                    }))
                    .addNode("review_plan", node_async(state -> {
                        generateReviewPlan(context);
                        return Map.of();
                    }))
                    .addEdge(START, "jd_analysis")
                    .addEdge("jd_analysis", "resume_match")
                    .addEdge("resume_match", "question_plan")
                    .addEdge("question_plan", "interview")
                    .addConditionalEdges("interview", edge_async(state -> afterInterview(context)),
                            Map.of("end", END, "continue", "weak_review"))
                    .addEdge("weak_review", "evaluation")
                    .addEdge("evaluation", "review_plan")
                    .addEdge("review_plan", END);
            CompiledGraph compiled = graph.compile();
            compiled.invoke(new HashMap<>());
            if (!context.userTerminated && context.state != null && context.state.getQaHistory().isEmpty()) {
                session.setStatus("FAILED");
                session.setErrorCode("NO_VALID_SCORE");
                session.setFinishedAt(LocalDateTime.now());
                sessionMapper.updateById(session);
            }
        } catch (InterviewTerminatedException exception) {
            return;
        } catch (InterviewInterruptedException exception) {
            session.setStatus("INTERRUPTED");
            session.setErrorCode("INTERRUPTED");
            session.setFinishedAt(LocalDateTime.now());
            sessionMapper.updateById(session);
            callbacks.onStageChange("interrupted", "断线超过 10 分钟，面试已中断");
        } catch (Exception exception) {
            InterviewSession current = sessionMapper.selectById(interviewId);
            if (current != null && "TERMINATED".equals(current.getStatus())) {
                return;
            }
            session.setStatus("FAILED");
            session.setErrorCode("INTERVIEW_FAILED");
            session.setFinishedAt(LocalDateTime.now());
            sessionMapper.updateById(session);
            if (exception instanceof BusinessException businessException) {
                throw businessException;
            }
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "面试流程失败");
        }
    }

    /**
     * 执行旧 JD 分析节点并保存识别岗位。
     *
     * @param context 面试上下文
     */
    private void analyzeJD(Ctx context) {
        ensureActive(context);
        context.callbacks.onStageChange("jd_analysis", "正在分析岗位 JD...");
        context.jdAnalysis = jdAnalyzer.analyze(context.session.getJdText());
        context.session.setPosition(context.jdAnalysis.getPosition());
        sessionMapper.updateById(context.session);
        context.callbacks.onStageChange("jd_analysis_done",
                String.format("JD 分析完成：%s - %s",
                        context.jdAnalysis.getPosition(), context.jdAnalysis.getExperienceLevel()));
    }

    /**
     * 执行旧简历匹配节点。
     *
     * @param context 面试上下文
     */
    private void matchResume(Ctx context) {
        ensureActive(context);
        context.callbacks.onStageChange("resume_match", "正在分析简历匹配度...");
        Resume resume = new Resume();
        resume.setRawText(context.session.getResumeText());
        context.matchResult = resumeMatcher.match(context.jdAnalysis, resume);
        context.callbacks.onStageChange("resume_match_done",
                String.format("简历匹配完成，综合匹配度：%.0f%%", context.matchResult.getOverallScore()));
    }

    /**
     * 加载相关薄弱点，使用混合检索匹配 BASIC 原题，未匹配或故障方向交给 LLM。
     *
     * @param context 面试上下文
     */
    private void planQuestions(Ctx context) {
        ensureActive(context);
        String weakPointsContext = loadWeakPoints(context);
        context.callbacks.onStageChange("question_plan", "正在规划出题方向...");
        QuestionDirectionPlan directionPlan = questionPlanner.planDirections(
                context.jdAnalysis, context.matchResult, weakPointsContext);
        List<PlannedQuestion> matched = new ArrayList<>();
        List<QuestionDirection> unmatched = new ArrayList<>();
        List<Long> selectedBankIds = readList(context.session.getSelectedBankIdsJson(), new TypeReference<>() {
        });
        boolean degraded = false;
        context.callbacks.onStageChange("rag_retrieval", "正在按出题方向从知识库检索匹配题目...");
        for (QuestionDirection direction : directionPlan.getDirections()) {
            ensureActive(context);
            if (!"basic".equals(direction.getType())) {
                unmatched.add(direction);
                continue;
            }
            String query = direction.getSearchQuery() == null || direction.getSearchQuery().isEmpty()
                    ? direction.getTopic() : direction.getSearchQuery();
            try {
                List<QuestionDTO> results = hybridRetriever.retrieve(
                        context.session.getUserId(), selectedBankIds, query, 10)
                        .stream().map(com.interviewstar.platform.rag.RetrievedQuestion::getQuestion).toList();
                if (results.isEmpty()) {
                    unmatched.add(direction);
                    continue;
                }
                QuestionDTO source = results.get(0);
                matched.add(PlannedQuestion.builder()
                        .content(source.getContent())
                        .type("basic")
                        .difficulty(direction.getDifficulty())
                        .skills(direction.getSkills())
                        .followUps(List.of())
                        .reference(source.getAnswer())
                        .source(String.valueOf(source.getId()))
                        .build());
            } catch (Exception exception) {
                degraded = true;
                unmatched.add(direction);
                log.warn("[Interview:RAG] 检索失败，方向转交 LLM: {}", exception.getMessage());
            }
        }
        if (degraded) {
            context.callbacks.onStageChange("rag_degraded", "题库检索不可用，已降级为 LLM 出题");
        }
        context.callbacks.onStageChange("rag_retrieval_done",
                String.format("题库检索完成，%d 道用原题，%d 道由 LLM 出题", matched.size(), unmatched.size()));
        List<PlannedQuestion> generated = new ArrayList<>();
        int directionTotal = unmatched.size();
        for (int start = 0; start < directionTotal; start += ASSEMBLY_BATCH_SIZE) {
            ensureActive(context);
            int end = Math.min(start + ASSEMBLY_BATCH_SIZE, directionTotal);
            context.callbacks.onStageChange("question_assemble",
                    String.format("正在分批生成题目：已处理 %d/%d，剩余 %d 个方向",
                            start, directionTotal, directionTotal - start), start, directionTotal);
            QuestionDirectionPlan batch = new QuestionDirectionPlan();
            batch.setDirections(unmatched.subList(start, end));
            QuestionPlan plan = questionPlanner.assembleQuestions(context.jdAnalysis, context.matchResult,
                    batch, Collections.nCopies(batch.getDirections().size(), ""));
            if (plan != null && plan.getQuestions() != null) {
                generated.addAll(plan.getQuestions());
            }
            context.callbacks.onStageChange("question_assemble",
                    String.format("题目生成进度：已处理 %d/%d，剩余 %d 个方向",
                            end, directionTotal, directionTotal - end), end, directionTotal);
        }
        List<PlannedQuestion> all = new ArrayList<>(matched);
        all.addAll(generated);
        for (int i = 0; i < all.size(); i++) {
            all.get(i).setId("q" + (i + 1));
        }
        int basic = 0;
        int experience = 0;
        int design = 0;
        for (PlannedQuestion question : all) {
            switch (question.getType()) {
                case "basic" -> basic++;
                case "experience" -> experience++;
                case "design" -> design++;
                default -> {
                }
            }
        }
        context.questionPlan = new QuestionPlan();
        context.questionPlan.setTotalQuestions(all.size());
        context.questionPlan.setDistribution(new QuestionPlan.QuestionDistrib(basic, experience, design));
        context.questionPlan.setQuestions(all);
        context.callbacks.onStageChange("question_plan_done",
                String.format("出题计划完成，共 %d 道题（基础%d/经历%d/设计%d）",
                        all.size(), basic, experience, design));
    }

    /**
     * 执行分阶段提问、快照、回答、真实评分、条件追问和动态难度调节。
     *
     * @param context 面试上下文
     * @throws InterviewInterruptedException 断线超时
     */
    private void interview(Ctx context) throws InterviewInterruptedException {
        ensureActive(context);
        StageScheduler scheduler = new StageScheduler(StageScheduler.DEFAULT_STAGES,
                context.questionPlan.getQuestions(), (current, right, wrong) -> questionPlanner.adjustDifficulty(
                        InterviewState.builder().currentDifficulty(current)
                                .consecutiveRight(right).consecutiveWrong(wrong).build()));
        InterviewState state = new InterviewState();
        state.setSessionId(String.valueOf(context.session.getId()));
        state.setTotalQuestions(scheduler.totalToAsk());
        state.setCurrentDifficulty("medium");
        state.setQaHistory(new ArrayList<>());
        context.state = state;
        context.session.setStatus("INTERVIEWING");
        if (context.session.getStartedAt() == null) {
            context.session.setStartedAt(LocalDateTime.now());
        }
        sessionMapper.updateById(context.session);
        context.callbacks.onStageChange("interview", "面试正式开始！");

        boolean terminated = false;
        int asked = 0;
        while (true) {
            StageScheduler.Picked picked = scheduler.next();
            if (picked == null) {
                break;
            }
            PlannedQuestion question = picked.question();
            asked++;
            state.setCurrentQuestion(asked);
            state.setCurrentDifficulty(picked.difficulty());
            String questionText = interviewer.askQuestion(state, question, context.jdAnalysis.getPosition());
            questionText += question.getSource() != null && !"llm".equals(question.getSource())
                    ? "\n\n`[来源: 题库 " + question.getSource() + "]`" : "\n\n`[来源: LLM 出题]`";
            InterviewQuestion snapshot = saveSnapshot(context.session.getId(), asked, question, questionText);
            context.callbacks.onQuestion(asked, questionText, state.getTotalQuestions());

            String answer;
            try {
                answer = context.callbacks.getUserAnswer();
            } catch (UserQuitException exception) {
                terminated = true;
                context.callbacks.onStageChange("terminated",
                        String.format("用户主动终止面试（已完成 %d/%d 题）", state.getQaHistory().size(), state.getTotalQuestions()));
                break;
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new InterviewInterruptedException();
            }
            snapshot.setUserAnswer(answer);
            snapshot.setAnsweredAt(LocalDateTime.now());
            questionMapper.updateById(snapshot);

            AnswerScore score;
            try {
                score = interviewer.scoreAnswer(question, answer);
            } catch (ScoreEvaluationException exception) {
                snapshot.setScore(null);
                snapshot.setScoreStatus("FAILED");
                snapshot.setFeedback("评分失败：模型输出在重试后仍无效");
                questionMapper.updateById(snapshot);
                context.callbacks.onStageChange("score_failed", "本题评分失败，已记录且不使用默认分数");
                continue;
            }
            saveScore(snapshot, score);
            context.callbacks.onScore(score);
            updateProfile(context, state, question, score, asked);

            QAPair pair = new QAPair();
            pair.setQuestion(question);
            pair.setUserAnswer(answer);
            pair.setScore(score.getScore());
            pair.setFeedback(score.getFeedback());
            boolean followUp = score.isShouldFollowUp() && score.getScore() >= 30 && score.getScore() < 80
                    && score.getKeyPointsMissed() != null && !score.getKeyPointsMissed().isEmpty();
            if (followUp) {
                boolean quitDuringFollowUp = processFollowUp(context, state, snapshot, pair, question, score);
                if (quitDuringFollowUp) {
                    state.getQaHistory().add(pair);
                    terminated = true;
                    break;
                }
            }
            state.getQaHistory().add(pair);
            scheduler.record(score.getScore());
            state.setConsecutiveRight(scheduler.getConsecRight());
            state.setConsecutiveWrong(scheduler.getConsecWrong());
            if (question.getSkills() != null) {
                for (String skill : question.getSkills()) {
                    try {
                        weakPointService.record(context.session.getUserId(), skill, score.getScore());
                    } catch (Exception exception) {
                        log.warn("[Orchestrator] 更新薄弱点失败（不影响主流程）: {}", exception.getMessage());
                    }
                }
            }
        }
        context.userTerminated = terminated;
        if (terminated) {
            context.session.setStatus("TERMINATED");
            context.session.setFinishedAt(LocalDateTime.now());
            sessionMapper.updateById(context.session);
            if (state.getQaHistory().isEmpty()) {
                context.callbacks.onStageChange("completed", "面试未作答即终止，不生成评估报告。");
            }
        }
    }

    /**
     * 处理 [30,80) 且有遗漏点的条件追问，追问同样使用真实评分。
     *
     * @param context 上下文
     * @param state 面试状态
     * @param snapshot 快照
     * @param pair 问答记录
     * @param question 原题
     * @param score 主回答评分
     * @return 追问期间主动退出返回 true
     * @throws InterviewInterruptedException 断线超时
     */
    private boolean processFollowUp(Ctx context, InterviewState state, InterviewQuestion snapshot,
                                    QAPair pair, PlannedQuestion question, AnswerScore score)
            throws InterviewInterruptedException {
        try {
            String followUpText = interviewer.followUp(state, question, pair.getUserAnswer(),
                    score.getFeedback(), score.getKeyPointsMissed(), context.jdAnalysis.getPosition());
            snapshot.setFollowUpQuestion(followUpText);
            questionMapper.updateById(snapshot);
            context.callbacks.onQuestion(snapshot.getQuestionNo(), "[追问] " + followUpText,
                    state.getTotalQuestions());
            String followUpAnswer = context.callbacks.getUserAnswer();
            pair.setFollowUpUsed(true);
            pair.setUserAnswer(pair.getUserAnswer() + "\n[追问回答] " + followUpAnswer);
            snapshot.setFollowUpAnswer(followUpAnswer);
            questionMapper.updateById(snapshot);
            AnswerScore followUpScore = interviewer.scoreAnswer(question, followUpAnswer);
            snapshot.setFollowUpScore(BigDecimal.valueOf(followUpScore.getScore()));
            questionMapper.updateById(snapshot);
            context.callbacks.onScore(followUpScore);
            return false;
        } catch (UserQuitException exception) {
            context.callbacks.onStageChange("terminated", "用户在追问期间主动终止面试");
            return true;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new InterviewInterruptedException();
        } catch (ScoreEvaluationException exception) {
            snapshot.setFollowUpScore(null);
            questionMapper.updateById(snapshot);
            context.callbacks.onStageChange("score_failed", "追问评分失败，未保存虚构分数");
            return false;
        } catch (Exception exception) {
            log.warn("[Interviewer] 追问失败: {}", exception.getMessage());
            return false;
        }
    }

    /**
     * 在展示前写入题目与参考答案快照，来源只可能是 BANK 或 LLM。
     *
     * @param interviewId 面试 ID
     * @param questionNo 题号
     * @param question 候选题
     * @param displayedText 实际展示文本
     * @return 已持久化快照
     */
    private InterviewQuestion saveSnapshot(Long interviewId, int questionNo,
                                           PlannedQuestion question, String displayedText) {
        boolean fromBank = question.getSource() != null && !question.getSource().isEmpty()
                && !"llm".equals(question.getSource());
        InterviewQuestion snapshot = new InterviewQuestion();
        snapshot.setInterviewId(interviewId);
        snapshot.setQuestionNo(questionNo);
        snapshot.setSourceQuestionId(fromBank ? Long.valueOf(question.getSource()) : null);
        snapshot.setSourceType(fromBank ? "BANK" : "LLM");
        snapshot.setQuestionSnapshot(displayedText);
        snapshot.setReferenceSnapshot(question.getReference());
        snapshot.setType(question.getType().toUpperCase());
        snapshot.setDifficulty(question.getDifficulty().toUpperCase());
        snapshot.setSkillsJson(writeJson(question.getSkills()));
        snapshot.setScoreStatus("PENDING");
        if (questionMapper.insert(snapshot) != 1) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "题目快照保存失败");
        }
        return snapshot;
    }

    /**
     * 保存有效主回答评分。
     *
     * @param snapshot 快照
     * @param score 评分
     */
    private void saveScore(InterviewQuestion snapshot, AnswerScore score) {
        snapshot.setScore(BigDecimal.valueOf(score.getScore()));
        snapshot.setScoreStatus("SCORED");
        snapshot.setFeedback(score.getFeedback());
        snapshot.setKeyPointsHitJson(writeJson(score.getKeyPointsHit()));
        snapshot.setKeyPointsMissedJson(writeJson(score.getKeyPointsMissed()));
        questionMapper.updateById(snapshot);
    }

    /**
     * 按旧行为尽力更新候选人画像，失败不影响问答主流程。
     *
     * @param context 上下文
     * @param state 状态
     * @param question 原题
     * @param score 评分
     * @param questionNumber 题号
     */
    private void updateProfile(Ctx context, InterviewState state, PlannedQuestion question,
                               AnswerScore score, int questionNumber) {
        try {
            String profile = interviewer.updateCandidateProfile(
                    state.getCandidateProfile(), questionNumber, question, score);
            state.setCandidateProfile(profile);
            context.session.setCandidateProfile(profile);
            sessionMapper.updateById(context.session);
        } catch (Exception exception) {
            log.warn("[Profile] 画像更新失败（不影响主流程）: {}", exception.getMessage());
        }
    }

    /**
     * 面试后的旧条件分支：未答退出直接结束，其余进入低分巩固。
     *
     * @param context 上下文
     * @return end 或 continue
     */
    private String afterInterview(Ctx context) {
        if (context.state == null || context.state.getQaHistory().isEmpty()) {
            return "end";
        }
        return "continue";
    }

    /**
     * 使用问答中的冻结参考答案进行低分巩固，不重新读取当前题库。
     *
     * @param context 上下文
     */
    private void reviewWeakQuestions(Ctx context) {
        ensureActive(context);
        List<QAPair> weak = context.state.getQaHistory().stream()
                .filter(pair -> pair.getScore() < 60).toList();
        if (weak.isEmpty()) {
            return;
        }
        context.callbacks.onStageChange("review_weak", String.format("正在对 %d 道低分题目进行巩固...", weak.size()));
        int index = 0;
        for (QAPair pair : weak) {
            String reference = pair.getQuestion().getReference();
            if (reference != null && !reference.isBlank()) {
                index++;
                context.callbacks.onQuestion(0, String.format(
                        "**低分题目巩固 %d/%d**\n\n**题目：** %s\n\n**你的得分：** %.0f\n\n**参考答案：**\n%s",
                        index, weak.size(), pair.getQuestion().getContent(), pair.getScore(), reference));
            }
        }
        context.callbacks.onStageChange("review_weak_done", "低分题目巩固完成");
    }

    /**
     * 基于已完成问答生成评估报告，保存报告事实并推送旧 Markdown 协议。
     *
     * @param context 上下文
     */
    private void evaluate(Ctx context) {
        ensureActive(context);
        context.callbacks.onStageChange("evaluation",
                context.userTerminated ? "正在基于已完成问答生成评估报告..." : "正在生成评估报告...");
        context.session.setStatus("EVALUATING");
        sessionMapper.updateById(context.session);
        context.evaluation = evaluator.evaluate(context.state, context.jdAnalysis.getPosition(),
                null, context.userTerminated);
        context.callbacks.onReport(Evaluator.formatReport(context.evaluation));

        InterviewReport report = new InterviewReport();
        report.setInterviewId(context.session.getId());
        report.setOverallScore(BigDecimal.valueOf(context.evaluation.getOverallScore()));
        report.setOverallLevel(context.evaluation.getOverallLevel());
        report.setDimensionScoreJson(writeJson(context.evaluation.getDimensionScore()));
        report.setStrengthsJson(writeJson(context.evaluation.getStrengths()));
        report.setWeaknessesJson(writeJson(context.evaluation.getWeaknesses()));
        report.setReportJson(writeJson(context.evaluation));
        reportMapper.insert(report);
        context.reportEntity = report;
    }

    /**
     * 生成并保存复习计划，正常完成置 COMPLETED，提前终止保持 TERMINATED。
     *
     * @param context 上下文
     */
    private void generateReviewPlan(Ctx context) {
        ensureActive(context);
        context.callbacks.onStageChange("review_plan", "正在生成复习计划...");
        context.reviewPlan = reviewPlanner.plan(context.evaluation);
        context.callbacks.onReviewPlan(ReviewPlanner.formatReviewPlan(context.reviewPlan));
        context.reportEntity.setReviewPlanJson(writeJson(context.reviewPlan));
        reportMapper.updateById(context.reportEntity);

        context.session.setStatus(context.userTerminated ? "TERMINATED" : "COMPLETED");
        context.session.setFinishedAt(LocalDateTime.now());
        sessionMapper.updateById(context.session);
        context.callbacks.onStageChange("completed",
                context.userTerminated ? "已完成面试提前终止后的报告。" : "面试流程全部完成！");
    }

    /**
     * 在阶段边界和逐方向规划前复查会话状态，用户终止或中断后停止后续 LLM 节点。
     *
     * @param context 面试上下文
     */
    private void ensureActive(Ctx context) {
        InterviewSession current = sessionMapper.selectById(context.session.getId());
        if (current == null) {
            throw new InterviewTerminatedException();
        }
        boolean terminatedWithAnswers = context.userTerminated && context.state != null
                && context.state.getQaHistory() != null && !context.state.getQaHistory().isEmpty();
        if ("INTERRUPTED".equals(current.getStatus())
                || ("TERMINATED".equals(current.getStatus()) && !terminatedWithAnswers)) {
            throw new InterviewTerminatedException();
        }
        context.session = current;
    }

    /**
     * 加载 30 天内、与 JD 相关的前五个薄弱点。
     *
     * @param context 上下文
     * @return 规划 Prompt 上下文
     */
    private String loadWeakPoints(Ctx context) {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(30);
        List<String> jdSkills = collectJdSkills(context.jdAnalysis);
        List<UserWeakPoint> points = weakPointMapper.selectList(null).stream()
                .filter(point -> point.getUserId().equals(context.session.getUserId()))
                .filter(point -> point.getLastSeen() != null && !point.getLastSeen().isBefore(cutoff))
                .filter(point -> jdSkills.stream().anyMatch(skill -> relevant(point.getTopic(), skill)))
                .sorted((left, right) -> left.getLatestScore().compareTo(right.getLatestScore()))
                .limit(5)
                .toList();
        if (points.isEmpty()) {
            return "";
        }
        context.callbacks.onStageChange("memory_loaded",
                String.format("已加载 %d 个与当前 JD 相关的历史薄弱点，将针对性出题", points.size()));
        return points.stream().map(point -> String.format("- %s：历史得分 %.0f，被考察 %d 次，答错 %d 次",
                        point.getTopic(), point.getLatestScore().doubleValue(), point.getHitCount(), point.getWrongCount()))
                .reduce((left, right) -> left + "\n" + right).orElse("");
    }

    /**
     * 收集 JD 技能与主题关键词并转小写。
     *
     * @param analysis JD 分析
     * @return 关键词列表
     */
    private List<String> collectJdSkills(JDAnalysis analysis) {
        List<String> skills = new ArrayList<>();
        if (analysis.getRequiredSkills() != null) {
            analysis.getRequiredSkills().forEach(skill -> skills.add(skill.getName().toLowerCase()));
        }
        if (analysis.getPreferredSkills() != null) {
            analysis.getPreferredSkills().forEach(skill -> skills.add(skill.getName().toLowerCase()));
        }
        if (analysis.getKeyTopics() != null) {
            analysis.getKeyTopics().forEach(topic -> skills.add(topic.toLowerCase()));
        }
        return skills;
    }

    /**
     * 保留旧薄弱点主题与 JD 技能相互包含的相关性判断。
     *
     * @param topic 薄弱点
     * @param skill JD 技能
     * @return 相关返回 true
     */
    private boolean relevant(String topic, String skill) {
        String value = topic.toLowerCase();
        return value.contains(skill) || skill.contains(value);
    }

    /**
     * 将列表序列化为 JSON。
     *
     * @param value 列表
     * @return JSON 文本
     */
    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value == null ? List.of() : value);
        } catch (JsonProcessingException exception) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "面试快照序列化失败");
        }
    }

    /**
     * 读取数据库 JSON 列表。
     *
     * @param json JSON 文本
     * @param type 目标类型
     * @return 列表
     * @param <T> 元素类型
     */
    private <T> List<T> readList(String json, TypeReference<List<T>> type) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException exception) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "面试配置读取失败");
        }
    }

    /**
     * 用户终止或断线中断后用于停止后续图节点的内部异常。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private static final class InterviewTerminatedException extends RuntimeException {
    }

    /**
     * 单次面试上下文，业务对象由节点闭包共享而不进入 StateGraph 深拷贝状态。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private static final class Ctx {
        private InterviewSession session;
        private final InterviewCallbacks callbacks;
        private JDAnalysis jdAnalysis;
        private ResumeMatchResult matchResult;
        private QuestionPlan questionPlan;
        private InterviewState state;
        private EvaluationReport evaluation;
        private ReviewPlan reviewPlan;
        private InterviewReport reportEntity;
        private boolean userTerminated;

        /**
         * 创建单次面试上下文。
         *
         * @param session 会话事实
         * @param callbacks 回调
         */
        private Ctx(InterviewSession session, InterviewCallbacks callbacks) {
            this.session = session;
            this.callbacks = callbacks;
        }
    }
}
