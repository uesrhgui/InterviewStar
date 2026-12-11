package com.interviewstar.platform.interview.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.InvocationTargetException;
import java.util.List;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

/**
 * 面试 Agent 合约测试，验证旧结构化 Prompt 输出解析、动态难度和评分失败真实性。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class InterviewAgentTest {

    private static final String AGENT_PACKAGE = "com.interviewstar.platform.interview.agent.";
    private static final String MODEL_PACKAGE = "com.interviewstar.platform.interview.model.";

    /**
     * 在测试前确认目标 Agent 与模型存在，缺失时给出断言失败。
     */
    @BeforeEach
    void requireImplementations() {
        for (String type : List.of("QuestionPlanner", "Interviewer", "JDAnalyzer", "ResumeMatcher")) {
            required(AGENT_PACKAGE, type);
        }
        for (String type : List.of("InterviewState", "AnswerScore", "JDAnalysis", "Resume", "ResumeMatchResult")) {
            required(MODEL_PACKAGE, type);
        }
    }

    /**
     * 验证连续两次高分升档、两次低分降档以及不足两次保持旧难度。
     */
    @Test
    void difficultyAdjustmentMatchesOldThresholds() throws Exception {
        Object planner = construct(AGENT_PACKAGE, "QuestionPlanner", mock(ChatModel.class));

        assertThat(adjust(planner, "medium", 1, 0)).isEqualTo("medium");
        assertThat(adjust(planner, "medium", 2, 0)).isEqualTo("hard");
        assertThat(adjust(planner, "easy", 2, 0)).isEqualTo("medium");
        assertThat(adjust(planner, "hard", 0, 2)).isEqualTo("medium");
        assertThat(adjust(planner, "medium", 0, 2)).isEqualTo("easy");
        assertThat(adjust(planner, "hard", 0, 1)).isEqualTo("hard");
    }

    /**
     * 验证畸形评分 JSON 只重试一次，随后抛出明确评分异常且不提供默认 50 分。
     */
    @Test
    void malformedScoreRetriesOnceAndNeverReturnsDefaultFifty() throws Exception {
        ChatModel chatModel = mock(ChatModel.class);
        stubText(chatModel, "not-json");
        Object interviewer = construct(AGENT_PACKAGE, "Interviewer", chatModel);
        Object question = plannedQuestion();

        assertThatThrownBy(() -> call(interviewer, "scoreAnswer",
                new Class<?>[] {required(MODEL_PACKAGE, "PlannedQuestion"), String.class}, question, "回答"))
                .isInstanceOf(Class.forName(AGENT_PACKAGE + "ScoreEvaluationException"))
                .hasMessageContaining("评分失败");
        verify(chatModel, times(2)).call(any(Prompt.class));
    }

    /**
     * 验证越界评分同样不能包装成有效分数。
     */
    @Test
    void outOfRangeScoreIsRejected() throws Exception {
        ChatModel chatModel = mock(ChatModel.class);
        stubText(chatModel, "{\"score\":101,\"feedback\":\"无效\",\"should_follow_up\":false}");
        Object interviewer = construct(AGENT_PACKAGE, "Interviewer", chatModel);

        assertThatThrownBy(() -> call(interviewer, "scoreAnswer",
                new Class<?>[] {required(MODEL_PACKAGE, "PlannedQuestion"), String.class}, plannedQuestion(), "回答"))
                .isInstanceOf(Class.forName(AGENT_PACKAGE + "ScoreEvaluationException"));
        verify(chatModel, times(2)).call(any(Prompt.class));
    }

    /**
     * 验证合法评分原值、命中和遗漏要点均被保留。
     */
    @Test
    void validScoreIsParsedWithoutAlteration() throws Exception {
        ChatModel chatModel = mock(ChatModel.class);
        stubText(chatModel, "{\"score\":42,\"feedback\":\"部分覆盖\",\"key_points_hit\":[\"A\"],"
                + "\"key_points_missed\":[\"B\"],\"should_follow_up\":true}");
        Object interviewer = construct(AGENT_PACKAGE, "Interviewer", chatModel);

        Object score = call(interviewer, "scoreAnswer",
                new Class<?>[] {required(MODEL_PACKAGE, "PlannedQuestion"), String.class}, plannedQuestion(), "回答");

        assertThat(call(score, "getScore")).isEqualTo(42D);
        assertThat(call(score, "getFeedback")).isEqualTo("部分覆盖");
        assertThat(call(score, "isShouldFollowUp")).isEqualTo(true);
    }

    /**
     * 验证 JD 分析保留岗位、技能、难度与原始 JD 字段。
     */
    @Test
    void jdAnalysisRetainsStructuredFieldsAndRawText() throws Exception {
        ChatModel chatModel = mock(ChatModel.class);
        stubText(chatModel, "{\"position\":\"Java 后端\",\"company\":\"示例\","
                + "\"required_skills\":[{\"name\":\"Java\",\"category\":\"language\",\"importance\":\"must\"}],"
                + "\"preferred_skills\":[],\"experience_level\":\"mid\","
                + "\"responsibilities\":[\"开发\"],\"key_topics\":[\"并发\"]}");
        Object analyzer = construct(AGENT_PACKAGE, "JDAnalyzer", chatModel);

        Object result = call(analyzer, "analyze", new Class<?>[] {String.class}, "原始 JD");

        assertThat(call(result, "getPosition")).isEqualTo("Java 后端");
        assertThat(call(result, "getExperienceLevel")).isEqualTo("mid");
        assertThat(call(result, "getRawJD")).isEqualTo("原始 JD");
    }

    /**
     * 验证简历匹配保留匹配分数、优势与重点关注方向。
     */
    @Test
    void resumeMatchRetainsStructuredFields() throws Exception {
        ChatModel chatModel = mock(ChatModel.class);
        stubText(chatModel, "{\"overall_score\":75,\"skill_match\":[],\"strengths\":[\"基础\"],"
                + "\"weaknesses\":[],\"focus_areas\":[\"并发\"],\"resume_gaps\":[]}");
        Object matcher = construct(AGENT_PACKAGE, "ResumeMatcher", chatModel);
        Object jd = required(MODEL_PACKAGE, "JDAnalysis").getConstructor().newInstance();
        Object resume = required(MODEL_PACKAGE, "Resume").getConstructor().newInstance();
        call(resume, "setRawText", new Class<?>[] {String.class}, "简历原文");

        Object result = call(matcher, "match",
                new Class<?>[] {required(MODEL_PACKAGE, "JDAnalysis"), required(MODEL_PACKAGE, "Resume")}, jd, resume);

        assertThat(call(result, "getOverallScore")).isEqualTo(75D);
        assertThat(call(result, "getStrengths")).isEqualTo(List.of("基础"));
    }

    /**
     * 调用旧动态难度算法。
     *
     * @param planner 规划器
     * @param current 当前难度
     * @param right 连续高分次数
     * @param wrong 连续低分次数
     * @return 调整后难度
     * @throws Exception 反射调用失败时抛出
     */
    private String adjust(Object planner, String current, int right, int wrong) throws Exception {
        Object state = required(MODEL_PACKAGE, "InterviewState").getConstructor().newInstance();
        call(state, "setCurrentDifficulty", new Class<?>[] {String.class}, current);
        call(state, "setConsecutiveRight", new Class<?>[] {int.class}, right);
        call(state, "setConsecutiveWrong", new Class<?>[] {int.class}, wrong);
        return (String) call(planner, "adjustDifficulty", new Class<?>[] {required(MODEL_PACKAGE, "InterviewState")}, state);
    }

    /**
     * 创建带题目与答案的候选题。
     *
     * @return 候选题
     * @throws Exception 反射创建失败时抛出
     */
    private Object plannedQuestion() throws Exception {
        Object question = required(MODEL_PACKAGE, "PlannedQuestion").getConstructor().newInstance();
        call(question, "setContent", new Class<?>[] {String.class}, "Java 并发问题");
        call(question, "setReference", new Class<?>[] {String.class}, "参考答案");
        return question;
    }

    /**
     * 配置模型始终返回指定文本。
     *
     * @param chatModel 模型替身
     * @param text 返回文本
     */
    private void stubText(ChatModel chatModel, String text) {
        when(chatModel.call(any(Prompt.class))).thenReturn(new ChatResponse(
                List.of(new Generation(new AssistantMessage(text)))));
    }

    /**
     * 创建具有单个 ChatModel 参数的 Agent。
     *
     * @param packageName 包名
     * @param type 类型名
     * @param chatModel 模型
     * @return Agent 实例
     * @throws Exception 反射创建失败时抛出
     */
    private Object construct(String packageName, String type, ChatModel chatModel) throws Exception {
        return required(packageName, type).getConstructor(ChatModel.class).newInstance(chatModel);
    }

    /**
     * 调用生产对象方法并透传业务异常。
     *
     * @param target 目标对象
     * @param name 方法名
     * @return 返回值
     * @throws Exception 调用失败时抛出
     */
    private Object call(Object target, String name) throws Exception {
        return call(target, name, new Class<?>[0]);
    }

    /**
     * 调用指定参数的生产方法。
     *
     * @param target 目标对象
     * @param name 方法名
     * @param parameterTypes 参数类型
     * @param arguments 实参
     * @return 返回值
     * @throws Exception 调用失败时抛出
     */
    private Object call(Object target, String name, Class<?>[] parameterTypes, Object... arguments) throws Exception {
        try {
            return target.getClass().getMethod(name, parameterTypes).invoke(target, arguments);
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
     * 加载必须存在的生产类型。
     *
     * @param packageName 包名
     * @param type 类型名
     * @return 生产类型
     */
    private Class<?> required(String packageName, String type) {
        try {
            return Class.forName(packageName + type);
        } catch (ClassNotFoundException exception) {
            return Assertions.fail("缺少待实现的面试类型: " + type, exception);
        }
    }
}
