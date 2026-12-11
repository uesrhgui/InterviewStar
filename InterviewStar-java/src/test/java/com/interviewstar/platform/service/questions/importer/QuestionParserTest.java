package com.interviewstar.platform.service.questions.importer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.prompt.Prompt;

/**
 * 题目解析器测试，使用真实解析实现与可控模型响应验证严格 JSON、归一化、去重和配额。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class QuestionParserTest {

    private static final String PARSER_CLASS =
            "com.interviewstar.platform.service.questions.importer.QuestionParser";

    private ChatModel chatModel;
    private Class<?> parserClass;

    /**
     * 初始化模型替身并加载待实现的解析器类型。
     */
    @BeforeEach
    void setUp() {
        chatModel = mock(ChatModel.class);
        parserClass = loadRequiredClass(PARSER_CLASS);
    }

    /**
     * 验证合法 JSON 保留旧解析流程，并将 project 与难度归一化为当前枚举。
     */
    @Test
    void parsesValidJsonAndNormalizesProjectType() throws Exception {
        stubResponses(validQuestionJson("project", "medium", "参考答案内容足够完整"));

        Object result = parse("一段完整题库原文");

        assertThat(intProperty(result, "getSuccess")).isEqualTo(1);
        assertThat(intProperty(result, "getLlmCallCount")).isEqualTo(1);
        Object question = questions(result).get(0);
        assertThat(stringProperty(question, "getType")).isEqualTo("EXPERIENCE");
        assertThat(stringProperty(question, "getDifficulty")).isEqualTo("MEDIUM");
        assertThat(stringProperty(result, "getModelName")).isEqualTo("qwen-plus");
        assertThat(stringProperty(result, "getPromptVersion")).isNotBlank();
    }

    /**
     * 验证原文缺答案不再被误判为失败，而是保留空答案并生成警告。
     */
    @Test
    void acceptsMissingAnswerWithWarning() throws Exception {
        stubResponses(validQuestionJson("basic", "easy", ""));

        Object result = parse("没有答案的题库原文");

        assertThat(intProperty(result, "getSuccess")).isEqualTo(1);
        assertThat(intProperty(result, "getFailed")).isZero();
        assertThat(questions(result).get(0)).extracting(q -> stringProperty(q, "getReference"))
                .isEqualTo("");
        assertThat((List<?>) property(result, "getWarnings"))
                .anySatisfy(warning -> assertThat(warning.toString()).contains("答案"));
    }

    /**
     * 验证截断 JSON 不按旧逻辑修补，重试一次仍失败后记录解析错误。
     */
    @Test
    void rejectsTruncatedJsonWithoutSemanticRepair() throws Exception {
        String truncated = "[{\"content\":\"这是一个完整且长度足够的面试问题\",\"reference\":\"完整参考答案\","
                + "\"difficulty\":\"easy\",\"type\":\"basic\",\"skills\":[\"Java\"]}";
        stubResponses(truncated, truncated);

        Object result = assertDoesNotThrow(() -> parse("被截断的模型输出"));

        assertThat(intProperty(result, "getSuccess")).isZero();
        assertThat(intProperty(result, "getFailed")).isEqualTo(1);
        assertThat(intProperty(result, "getLlmCallCount")).isEqualTo(2);
    }

    /**
     * 验证单段第一次返回畸形 JSON 时只重试一次，第二次合法则正常成功。
     */
    @Test
    void retriesMalformedJsonOnlyOnce() throws Exception {
        stubResponses("not-json", validQuestionJson("design", "hard", "完整的设计题参考答案"));

        Object result = assertDoesNotThrow(() -> parse("需要重试的题库原文"));

        assertThat(intProperty(result, "getSuccess")).isEqualTo(1);
        assertThat(intProperty(result, "getLlmCallCount")).isEqualTo(2);
    }

    /**
     * 验证跨段重复题目只保留一道，并记录可查询的去重警告。
     */
    @Test
    void deduplicatesSameContentAcrossSegments() throws Exception {
        stubResponses(validQuestionJson("basic", "easy", "重复题目的完整参考答案内容"),
                validQuestionJson("basic", "easy", "重复题目的完整参考答案内容"));
        String rawText = "## 第一部分\n" + "甲".repeat(8100) + "\n## 第二部分\n乙";

        Object result = parse(rawText);

        assertThat(intProperty(result, "getSuccess")).isEqualTo(1);
        assertThat((List<?>) property(result, "getWarnings"))
                .anySatisfy(warning -> assertThat(warning.toString()).contains("重复"));
        assertThat(intProperty(result, "getLlmCallCount")).isEqualTo(2);
    }

    /**
     * 验证空文本不会调用模型，也不会被包装成成功解析。
     */
    @Test
    void rejectsEmptyText() {
        assertThatThrownBy(() -> parse("   "))
                .rootCause().hasMessageContaining("空");
    }

    /**
     * 验证单次导入超过 500 道原始题目时触发明确配额错误。
     */
    @Test
    void enforcesQuestionQuota() throws Exception {
        List<Map<String, Object>> inputs = new ArrayList<>();
        for (int i = 0; i < 501; i++) {
            inputs.add(Map.of(
                    "content", "这是编号为" + i + "的完整面试问题内容",
                    "reference", "完整参考答案",
                    "difficulty", "easy",
                    "type", "basic",
                    "skills", List.of("Java")));
        }
        stubResponses(new ObjectMapper().writeValueAsString(inputs));

        Object result = assertDoesNotThrow(() -> parse("超过题目配额的题库"));

        assertThat(intProperty(result, "getSuccess")).isZero();
        assertThat(intProperty(result, "getLlmCallCount")).isEqualTo(1);
        assertThat((List<?>) property(result, "getErrors"))
                .anySatisfy(error -> assertThat(error.toString()).contains("500"));
    }

    /**
     * 验证多段累计超过 500 题后立即停止，保留已经发生的模型调用计数。
     */
    @Test
    void stopsAtQuestionQuotaAndKeepsModelCallCount() throws Exception {
        stubResponses(validQuestionsJson(300, "第一批"), validQuestionsJson(201, "第二批"), validQuestionsJson(1, "第三批"));

        Object result = assertDoesNotThrow(() -> parse(rawSegments(3)));

        assertThat(intProperty(result, "getSuccess")).isZero();
        assertThat(intProperty(result, "getLlmCallCount")).isEqualTo(2);
        assertThat((List<?>) property(result, "getErrors"))
                .anySatisfy(error -> assertThat(error.toString()).contains("500"));
    }

    /**
     * 验证达到 60 次模型调用后停止，且任务能够取得真实调用次数。
     */
    @Test
    void keepsModelCallCountWhenLlmQuotaIsReached() throws Exception {
        stubResponses("not-json");

        Object result = assertDoesNotThrow(() -> parse(rawSegments(31)));

        assertThat(intProperty(result, "getSuccess")).isZero();
        assertThat(intProperty(result, "getLlmCallCount")).isEqualTo(60);
        assertThat((List<?>) property(result, "getErrors"))
                .anySatisfy(error -> assertThat(error.toString()).contains("60"));
    }

    /**
     * 生成包含多个大标题块的原始文本。
     *
     * @param count 分段数量
     * @return 原始文本
     */
    private String rawSegments(int count) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < count; i++) {
            text.append("## 第").append(i).append("部分\n").append("甲".repeat(8100)).append('\n');
        }
        return text.toString();
    }

    /**
     * 生成指定数量的合法且内容不同的题目 JSON。
     *
     * @param count 题目数量
     * @param prefix 内容前缀
     * @return JSON 数组
     */
    private String validQuestionsJson(int count, String prefix) throws Exception {
        List<Map<String, Object>> inputs = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            inputs.add(Map.of(
                    "content", prefix + "第" + i + "道完整面试问题内容",
                    "reference", "完整参考答案",
                    "difficulty", "easy",
                    "type", "basic",
                    "skills", List.of("Java")));
        }
        return new ObjectMapper().writeValueAsString(inputs);
    }

    /**
     * 设置连续模型响应。
     *
     * @param responses JSON 或其他模型文本
     */
    private void stubResponses(String... responses) {
        ChatResponse[] values = new ChatResponse[responses.length];
        for (int i = 0; i < responses.length; i++) {
            values[i] = chatResponse(responses[i]);
        }
        when(chatModel.call(any(Prompt.class))).thenReturn(values[0], java.util.Arrays.copyOfRange(values, 1, values.length));
    }

    /**
     * 构造只有文本输出的模型响应。
     *
     * @param text 模型文本
     * @return 模型响应
     */
    private ChatResponse chatResponse(String text) {
        ChatResponse response = mock(ChatResponse.class);
        Generation generation = mock(Generation.class);
        AssistantMessage message = mock(AssistantMessage.class);
        when(response.getResult()).thenReturn(generation);
        when(generation.getOutput()).thenReturn(message);
        when(message.getText()).thenReturn(text);
        return response;
    }

    /**
     * 通过旧公开构造器创建解析器并调用旧 parseQuestionBank 签名。
     *
     * @param rawText 原始文本
     * @return 解析结果对象
     * @throws Exception 反射或业务异常
     */
    private Object parse(String rawText) throws Exception {
        Object parser = parserClass.getConstructor(ChatModel.class).newInstance(chatModel);
        try {
            return parserClass.getMethod("parseQuestionBank", String.class).invoke(parser, rawText);
        } catch (InvocationTargetException exception) {
            throw exception;
        }
    }

    /**
     * 生成单题模型 JSON。
     *
     * @param type 旧题型
     * @param difficulty 难度
     * @param reference 参考答案
     * @return JSON 数组
     */
    private String validQuestionJson(String type, String difficulty, String reference) {
        return "[{\"content\":\"这是一个完整且长度足够的面试问题\","
                + "\"reference\":\"" + reference + "\","
                + "\"difficulty\":\"" + difficulty + "\",\"type\":\"" + type + "\","
                + "\"skills\":[\"Java\",\"Spring\"]}]";
    }

    /**
     * 读取解析结果中的题目列表。
     *
     * @param result 解析结果
     * @return 题目列表
     */
    private List<?> questions(Object result) {
        return (List<?>) property(result, "getQuestions");
    }

    /**
     * 读取整数属性。
     *
     * @param target 目标对象
     * @param method 方法名
     * @return 整数值
     */
    private int intProperty(Object target, String method) {
        return ((Number) property(target, method)).intValue();
    }

    /**
     * 读取字符串属性。
     *
     * @param target 目标对象
     * @param method 方法名
     * @return 字符串值
     */
    private String stringProperty(Object target, String method) {
        return (String) property(target, method);
    }

    /**
     * 读取必需属性，缺少新契约时转换为断言失败。
     *
     * @param target 目标对象
     * @param method 方法名
     * @return 属性值
     */
    private Object property(Object target, String method) {
        try {
            return target.getClass().getMethod(method).invoke(target);
        } catch (NoSuchMethodException exception) {
            return org.assertj.core.api.Assertions.fail("Missing parser contract method: " + method, exception);
        } catch (IllegalAccessException | InvocationTargetException exception) {
            throw new AssertionError("Unable to read parser property: " + method, exception);
        }
    }

    /**
     * 加载待实现类型，缺失时给出明确断言失败。
     *
     * @param className 完整类名
     * @return 类型对象
     */
    private Class<?> loadRequiredClass(String className) {
        try {
            return Class.forName(className);
        } catch (ClassNotFoundException exception) {
            return org.assertj.core.api.Assertions.fail("Required parser is missing: " + className, exception);
        }
    }
}
