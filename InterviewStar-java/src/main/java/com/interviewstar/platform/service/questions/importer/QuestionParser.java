/**
 * @author: 公众号：IT杨秀才
 * @doc: AI模拟面试官 - Java版（Spring AI Alibaba）
 */
package com.interviewstar.platform.service.questions.importer;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.platform.common.exception.BusinessException;
import com.interviewstar.platform.common.exception.ErrorCode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 题库解析器：使用 LLM 将非结构化题库文本解析为结构化题目（与 Go 版本一致）
 * - 超过 maxSegmentLen 的文本按段落边界分段，逐段调用 LLM
 * - 校验题目字段合法性，严格解析 JSON，并记录模型调用与警告
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 *
 * TODO(后续优化)：保留旧解析器对 null 题项、超长单块和未知字段的既有行为，融合阶段不额外修补。
 */
@Slf4j
@Component
public class QuestionParser {

    // 单段最大字符数：Go 版用 25000（其 HTTP 客户端无超时、可硬扛），但 qwen-plus 对超大单段
    // 会生成超长 JSON（单次 >10 分钟），在有超时的 Java 客户端下必然超时。调小到 8000 后每段题目
    // 更少、LLM 输出更短（单次几十秒），解析结果一致、只是分更多段。可用环境变量覆盖。
    private static final int MAX_SEGMENT_LEN =
            Integer.parseInt(System.getenv().getOrDefault("QUESTION_SEGMENT_LEN", "8000"));
    private static final int MAX_SEGMENTS = Integer.parseInt(System.getenv().getOrDefault("IMPORT_MAX_SEGMENTS", "50"));
    private static final int MAX_QUESTIONS = Integer.parseInt(System.getenv().getOrDefault("IMPORT_MAX_QUESTIONS", "500"));
    private static final int MAX_LLM_CALLS = Integer.parseInt(System.getenv().getOrDefault("IMPORT_MAX_LLM_CALLS", "60"));
    private static final String MODEL_NAME = System.getenv().getOrDefault("LLM_MODEL", "qwen-plus");
    private static final String PROMPT_VERSION = "interview-agent-question-parser-v1";
    private static final String QUOTA_PREFIX = "配额超限：";
    private static final Set<String> VALID_DIFFICULTIES = Set.of("easy", "medium", "hard");
    private static final Map<String, String> TYPE_MAPPINGS = Map.of(
            "basic", "BASIC", "project", "EXPERIENCE", "design", "DESIGN", "algorithm", "ALGORITHM");
    private static final ObjectMapper objectMapper = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private static final String QUESTION_PARSER_PROMPT = """
            你是一个面试题库解析专家。请从以下文本中提取所有面试题，并转换为结构化 JSON 格式。

            ## 输入文本
            %s

            ## 输出要求

            请输出一个 JSON 数组，每道题包含以下字段：

            [
              {
                "content": "题目文本（完整的面试问题）",
                "reference": "参考答案或答案要点",
                "difficulty": "easy 或 medium 或 hard",
                "type": "basic 或 project 或 design 或 algorithm",
                "skills": ["技能标签1", "技能标签2"]
              }
            ]

            ## 严格规则（必须遵守）

            1. difficulty 只能是以下三个值之一：easy、medium、hard。根据题目考察深度判断。
            2. type 只能是以下四个值之一：
               - basic：基础知识/概念题
               - project：项目经验/实战题
               - design：系统设计/架构题
               - algorithm：算法/数据结构题
            3. skills 必须是非空数组，填写该题考察的技术方向（如 "Go"、"MySQL"、"Redis"、"微服务"等）。
            4. content 必须是完整的题目文本，不要截断。
            5. reference 必须完整照搬原文中的答案内容，不得改写、缩写或重新组织。如果原文没有答案，填空字符串 ""。
            6. 只输出 JSON 数组，不要输出任何其他文字。

            请严格按照上述格式输出，不要添加额外字段，不要修改字段名称。""";

    private final ChatModel chatModel;

    /**
     * 使用 Spring AI 模型创建解析器，保留旧构造器签名。
     *
     * @param chatModel 对话模型
     */
    public QuestionParser(ChatModel chatModel) {
        this.chatModel = chatModel;
    }

    /**
     * 单道结构化题目，保留旧字段命名。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ParsedQuestion {
        private String id;
        private String content;
        private String reference;
        private String difficulty;
        private String type;
        private List<String> skills;
    }

    /**
     * 单条解析错误或警告，保留旧序号与原因字段。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ParseError {
        private int index;
        private String reason;
    }

    /**
     * 分段解析汇总，保留旧计数与结果字段并增加警告和模型追踪信息。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ParseResult {
        private int total;
        private int success;
        private int failed;
        private List<ParseError> errors;
        private List<ParsedQuestion> questions;
        private List<ParseError> warnings;
        private int llmCallCount;
        private String modelName;
        private String promptVersion;
    }

    /**
     * 内部配额终止信号，只用于中断后续模型调用并保留当前进度。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private static class QuotaExceededException extends RuntimeException {

        /**
         * 创建配额终止信号。
         *
         * @param message 配额说明
         */
        private QuotaExceededException(String message) {
            super(message);
        }
    }

    /**
     * 解析非结构化题库文本为结构化题目，单段失败重试一次，成功与失败均明确记录。
     *
     * @param rawText 原始题库文本
     * @return 解析结果、警告、错误和模型调用统计
     */
    public ParseResult parseQuestionBank(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "题库文本内容为空");
        }
        List<String> segments = rawText.length() <= MAX_SEGMENT_LEN
                ? List.of(rawText) : splitByQuestion(rawText, MAX_SEGMENT_LEN);
        if (segments.size() > MAX_SEGMENTS) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "解析段数不能超过 " + MAX_SEGMENTS);
        }

        List<ParsedQuestion> allRaw = new ArrayList<>();
        List<ParsedQuestion> allParsed = new ArrayList<>();
        List<ParseError> allErrors = new ArrayList<>();
        List<ParseError> warnings = new ArrayList<>();
        int[] llmCallCount = {0};
        int segmentFailures = 0;
        boolean quotaExceeded = false;
        for (int i = 0; i < segments.size(); i++) {
            log.info("[question_parser] 解析第 {}/{} 段（{} 字符）...", i + 1, segments.size(), segments.get(i).length());
            try {
                List<ParsedQuestion> parsed = parseSegmentWithRetry(segments.get(i), llmCallCount);
                log.info("[question_parser] 第 {} 段解析出 {} 道题", i + 1, parsed.size());
                allRaw.addAll(parsed);
                if (allRaw.size() > MAX_QUESTIONS) {
                    allErrors.add(ParseError.builder().index(i + 1)
                            .reason(QUOTA_PREFIX + "单次导入题目数不能超过 " + MAX_QUESTIONS).build());
                    quotaExceeded = true;
                    break;
                }
            } catch (QuotaExceededException exception) {
                allErrors.add(ParseError.builder().index(i + 1).reason(QUOTA_PREFIX + exception.getMessage()).build());
                quotaExceeded = true;
                break;
            } catch (BusinessException exception) {
                throw exception;
            } catch (Exception exception) {
                segmentFailures++;
                allErrors.add(ParseError.builder().index(i + 1)
                        .reason("该段 AI 输出解析失败，重试一次后仍失败").build());
                log.warn("[question_parser] 第 {} 段解析失败: {}", i + 1, exception.getClass().getSimpleName());
            }
        }
        if (quotaExceeded) {
            int total = Math.max(1, allRaw.size() + segmentFailures);
            return ParseResult.builder()
                    .total(total)
                    .success(0)
                    .failed(total)
                    .errors(allErrors)
                    .questions(List.of())
                    .warnings(warnings)
                    .llmCallCount(llmCallCount[0])
                    .modelName(MODEL_NAME)
                    .promptVersion(PROMPT_VERSION)
                    .build();
        }

        Set<String> seenContents = new HashSet<>();
        long timestamp = Instant.now().getEpochSecond();
        for (int i = 0; i < allRaw.size(); i++) {
            int idx = i + 1;
            ParsedQuestion question = allRaw.get(i);
            String error = validateQuestion(question);
            if (error != null) {
                allErrors.add(ParseError.builder().index(idx).reason(error).build());
                continue;
            }
            if (!seenContents.add(question.getContent())) {
                allErrors.add(ParseError.builder().index(idx).reason("重复题目，已去重").build());
                warnings.add(ParseError.builder().index(idx).reason("重复题目，已去重").build());
                continue;
            }
            question.setId(String.format("user_%d_%d", timestamp, idx));
            allParsed.add(question);
            if (question.getReference().isEmpty()) {
                warnings.add(ParseError.builder().index(idx).reason("原文缺少答案，按空答案导入").build());
            }
        }

        return ParseResult.builder()
                .total(allParsed.size() + allErrors.size())
                .success(allParsed.size())
                .failed(allErrors.size())
                .errors(allErrors)
                .questions(allParsed)
                .warnings(warnings)
                .llmCallCount(llmCallCount[0])
                .modelName(MODEL_NAME)
                .promptVersion(PROMPT_VERSION)
                .build();
    }

    /**
     * 保留旧单段调用流程，并在外层增加最多一次重试。
     *
     * @param text 分段文本
     * @param llmCallCount 本次导入的调用计数
     * @return 单段解析题目
     */
    private List<ParsedQuestion> parseSegmentWithRetry(String text, int[] llmCallCount) {
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                return parseSegment(text, llmCallCount);
            } catch (QuotaExceededException exception) {
                throw exception;
            } catch (BusinessException exception) {
                throw exception;
            } catch (Exception exception) {
                if (attempt == 2) {
                    throw new RuntimeException("AI 输出不是合法 JSON 数组，重试一次后仍失败", exception);
                }
            }
        }
        return List.of();
    }

    /**
     * 对单段文本调用 LLM，并严格解析 JSON，不修复截断或畸形内容。
     *
     * @param text 分段文本
     * @param llmCallCount 本次导入的调用计数
     * @return 单段解析题目
     */
    private List<ParsedQuestion> parseSegment(String text, int[] llmCallCount) {
        if (llmCallCount[0] >= MAX_LLM_CALLS) {
            throw new QuotaExceededException("单次导入 LLM 调用次数不能超过 " + MAX_LLM_CALLS);
        }
        llmCallCount[0]++;
        String prompt = String.format(QUESTION_PARSER_PROMPT, text);
        ChatResponse response = chatModel.call(new Prompt(prompt));
        String content = extractJSONArray(response.getResult().getOutput().getText());
        try {
            return objectMapper.readValue(content, new TypeReference<>() {});
        } catch (Exception exception) {
            throw new RuntimeException("AI 输出不是合法 JSON 数组", exception);
        }
    }

    /**
     * 校验单道题的字段合法性
     */
    private String validateQuestion(ParsedQuestion q) {
        if (q.getContent() != null) q.setContent(q.getContent().trim());
        if (q.getReference() != null) q.setReference(q.getReference().trim());
        if (q.getDifficulty() != null) q.setDifficulty(q.getDifficulty().trim().toLowerCase());
        if (q.getType() != null) q.setType(q.getType().trim().toLowerCase());

        if (q.getContent() == null || q.getContent().length() < 10) {
            return String.format("content 长度不足（仅 %d 字符，要求 ≥ 10）",
                    q.getContent() == null ? 0 : q.getContent().length());
        }
        if (q.getReference() == null) {
            q.setReference("");
        }
        if (!q.getReference().isEmpty() && q.getReference().length() < 10) {
            return String.format("reference 长度不足（仅 %d 字符，要求 ≥ 10）", q.getReference().length());
        }
        if (q.getDifficulty() == null || !VALID_DIFFICULTIES.contains(q.getDifficulty())) {
            return String.format("difficulty 值 \"%s\" 不在合法枚举中（仅允许 easy/medium/hard）", q.getDifficulty());
        }
        q.setDifficulty(q.getDifficulty().toUpperCase());
        if (q.getType() == null || !TYPE_MAPPINGS.containsKey(q.getType())) {
            return String.format("type 值 \"%s\" 不在合法枚举中（仅允许 basic/project/design/algorithm）", q.getType());
        }
        q.setType(TYPE_MAPPINGS.get(q.getType()));
        if (q.getSkills() == null || q.getSkills().isEmpty()) {
            return "skills 为空数组";
        }
        List<String> cleaned = q.getSkills().stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
        if (cleaned.isEmpty()) {
            return "skills 全部为空字符串";
        }
        q.setSkills(cleaned);
        return null;
    }

    /**
     * 从 LLM 输出中提取 JSON 数组，仅允许去除完整代码块包裹，不截取或修复正文。
     *
     * @param text 模型原始输出
     * @return 待严格解析的 JSON 文本
     */
    static String extractJSONArray(String text) {
        String trimmed = text == null ? "" : text.trim();
        if (trimmed.startsWith("```") && trimmed.endsWith("```")) {
            int firstLineEnd = trimmed.indexOf('\n');
            if (firstLineEnd > 0) {
                return trimmed.substring(firstLineEnd + 1, trimmed.length() - 3).trim();
            }
        }
        return trimmed;
    }

    /**
     * 按题目标题边界分段
     */
    static List<String> splitByQuestion(String text, int maxLen) {
        String[] lines = text.split("\n");

        List<Integer> splitPoints = new ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            String trimmed = lines[i].trim();
            if (trimmed.startsWith("### ") || trimmed.startsWith("## ")) {
                splitPoints.add(i);
            }
        }

        if (splitPoints.isEmpty()) {
            return splitByParagraph(text, maxLen);
        }

        // 按标题切割成独立题目块
        List<String> blocks = new ArrayList<>();
        for (int i = 0; i < splitPoints.size(); i++) {
            int start = splitPoints.get(i);
            int end = (i + 1 < splitPoints.size()) ? splitPoints.get(i + 1) : lines.length;
            String block = String.join("\n", Arrays.copyOfRange(lines, start, end)).trim();
            if (!block.isEmpty()) {
                blocks.add(block);
            }
        }

        // 合并为不超过 maxLen 的段
        List<String> segments = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String b : blocks) {
            if (current.length() > 0 && current.length() + b.length() + 2 > maxLen) {
                segments.add(current.toString());
                current = new StringBuilder();
            }
            if (current.length() > 0) current.append("\n\n");
            current.append(b);
        }
        if (current.length() > 0) {
            segments.add(current.toString());
        }
        if (segments.isEmpty() && !text.isEmpty()) {
            segments.add(text);
        }
        return segments;
    }

    /**
     * 按段落边界分段（回退方案）
     */
    static List<String> splitByParagraph(String text, int maxLen) {
        String[] paragraphs = text.split("\n\n");
        List<String> segments = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        for (String p : paragraphs) {
            p = p.trim();
            if (p.isEmpty()) continue;

            if (current.length() > 0 && current.length() + p.length() + 2 > maxLen) {
                segments.add(current.toString());
                current = new StringBuilder();
            }

            if (current.length() == 0 && p.length() > maxLen) {
                segments.add(p);
                continue;
            }

            if (current.length() > 0) current.append("\n\n");
            current.append(p);
        }

        if (current.length() > 0) {
            segments.add(current.toString());
        }
        if (segments.isEmpty() && !text.isEmpty()) {
            segments.add(text);
        }
        return segments;
    }
}
