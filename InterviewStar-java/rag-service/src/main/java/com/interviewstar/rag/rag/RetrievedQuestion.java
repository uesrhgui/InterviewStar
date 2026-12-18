package com.interviewstar.rag.rag;

/**
 * RAG 召回候选，包含经权限复核和重排后的题目 ID、融合分数与召回来源。
 *
 * @param questionId 题目 ID
 * @param score 融合分数
 * @param source 召回来源：milvus、bm25 或 hybrid
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public record RetrievedQuestion(Long questionId, double score, String source) {
}
