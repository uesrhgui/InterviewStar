package com.interviewstar.platform.rag;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Component;

/**
 * LLM 重排策略，完整保留旧 Prompt、200 字符截断、全量 ID 排序和失败降级逻辑。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Slf4j
@Component
public class LlmRerankStrategy implements RerankStrategy {

    private static final String RERANK_PROMPT = """
            你是一个文档相关性排序专家。请根据用户查询，对以下【全部】候选文档按相关性从高到低重新排序。

            重要规则：必须包含上面所有候选文档的 ID，不要丢弃、不要过滤掉任何文档，只调整它们的先后顺序——把与查询最相关的排在最前面，不太相关的排在后面。

            用户查询：%s

            候选文档：
            %s

            请输出重排序后的【完整】文档 ID 列表（JSON 数组格式，从最相关到最不相关，必须包含上面出现的每一个文档 ID），只输出 JSON 数组，不要输出其他内容。
            示例输出：["doc_3", "doc_1", "doc_2"]""";

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final ChatModel chatModel;

    /**
     * 创建使用现有 ChatModel 的 LLM 重排策略。
     *
     * @param chatModel 聊天模型
     */
    public LlmRerankStrategy(ChatModel chatModel) {
        this.chatModel = chatModel;
    }

    /**
     * 返回 llm 策略标识。
     *
     * @return llm
     */
    @Override
    public String type() {
        return "llm";
    }

    /**
     * 调用大模型进行全量 ID 排序，漏返补回且异常时保持原始顺序。
     *
     * @param query 查询文本
     * @param docs 已授权候选文档
     * @param topN 返回数量
     * @return 重排结果
     */
    @Override
    public List<QuestionIndexDocument> rerank(String query, List<QuestionIndexDocument> docs, int topN) {
        if (docs == null || docs.size() <= 1) {
            return docs;
        }
        StringBuilder documentsText = new StringBuilder();
        Map<String, QuestionIndexDocument> documentMap = new HashMap<>();
        for (int i = 0; i < docs.size(); i++) {
            QuestionIndexDocument document = docs.get(i);
            String id = document.getId() != null && !document.getId().isEmpty()
                    ? document.getId() : "doc_" + i;
            documentMap.put(id, document);
            String content = document.getContent();
            if (content != null && content.length() > 200) {
                content = content.substring(0, 200) + "...";
            }
            documentsText.append(String.format("[%s] %s\n", id, content));
        }
        String prompt = String.format(RERANK_PROMPT, query, documentsText);
        try {
            ChatResponse response = chatModel.call(new Prompt(prompt));
            String responseText = response.getResult().getOutput().getText().trim();
            int start = responseText.indexOf('[');
            int end = responseText.lastIndexOf(']');
            if (start >= 0 && end > start) {
                responseText = responseText.substring(start, end + 1);
            }
            List<String> rankedIds = OBJECT_MAPPER.readValue(responseText, new TypeReference<>() {
            });
            List<QuestionIndexDocument> result = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (String id : rankedIds) {
                QuestionIndexDocument document = documentMap.get(id);
                if (document != null && seen.add(id)) {
                    result.add(document);
                }
            }
            for (int i = 0; i < docs.size(); i++) {
                QuestionIndexDocument document = docs.get(i);
                String id = document.getId() != null && !document.getId().isEmpty()
                        ? document.getId() : "doc_" + i;
                if (seen.add(id)) {
                    result.add(document);
                }
            }
            return result.size() > topN ? new ArrayList<>(result.subList(0, topN)) : result;
        } catch (Exception exception) {
            log.warn("[Reranker:llm] 重排序失败，返回原始顺序: {}", exception.getMessage());
            return docs.subList(0, Math.min(topN, docs.size()));
        }
    }
}
