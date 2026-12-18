package com.interviewstar.rag.rag;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.rag.model.entity.Question;
import com.interviewstar.rag.model.entity.QuestionBank;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 题目索引文档工厂，集中执行题库归属兼容判断、标签解析和索引元数据构造。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Component
public class QuestionIndexDocumentFactory {

    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {
    };

    private final ObjectMapper objectMapper;

    /**
     * 创建索引文档工厂。
     *
     * @param objectMapper JSON 转换器
     */
    public QuestionIndexDocumentFactory(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 判断题库是否与题目归属兼容且处于 AI 可检索状态。
     *
     * @param bank 题库
     * @param question 题目
     * @return 可索引返回 true
     */
    public boolean isIndexable(QuestionBank bank, Question question) {
        if (bank == null) {
            return false;
        }
        if ("SYSTEM".equals(question.getOwnerType())) {
            return "SYSTEM".equals(bank.getOwnerType())
                    && "PUBLIC".equals(bank.getVisibility()) && "READY".equals(bank.getStatus());
        }
        return "USER".equals(question.getOwnerType()) && "USER".equals(bank.getOwnerType())
                && question.getOwnerId() != null && question.getOwnerId().equals(bank.getOwnerId())
                && !"DISABLED".equals(bank.getStatus());
    }

    /**
     * 将题目事实转换为带稳定 ID 和完整权限元数据的索引文档。
     *
     * @param question 题目实体
     * @param bankIds 可检索题库 ID
     * @return 索引文档
     */
    public QuestionIndexDocument create(Question question, List<Long> bankIds) {
        return QuestionIndexDocument.builder()
                .id("q_" + question.getId())
                .questionId(question.getId())
                .title(question.getTitle())
                .content(question.getContent())
                .answer(question.getAnswer())
                .questionType(question.getQuestionType())
                .difficulty(question.getDifficulty())
                .tags(readList(question.getTagsJson()))
                .skills(readList(question.getSkillsJson()))
                .ownerType(question.getOwnerType())
                .ownerId(question.getOwnerId())
                .visibility("SYSTEM".equals(question.getOwnerType()) ? "PUBLIC" : "PRIVATE")
                .bankIds(bankIds)
                .contentHash(question.getContentHash())
                .build();
    }

    /**
     * 解析数据库 JSON 字符串数组，空值按空列表处理。
     *
     * @param json JSON 文本
     * @return 字符串列表
     */
    private List<String> readList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, STRING_LIST);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("题目标签数据格式错误", exception);
        }
    }
}
