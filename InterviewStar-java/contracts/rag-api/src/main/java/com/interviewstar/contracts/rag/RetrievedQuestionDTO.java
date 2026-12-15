package com.interviewstar.contracts.rag;

/**
 * RAG 候选题目结果。
 *
 * @param questionId 题目 ID
 * @param score 召回分数
 * @param source 召回来源
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public record RetrievedQuestionDTO(Long questionId, double score, String source) {
}
