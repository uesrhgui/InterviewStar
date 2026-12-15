package com.interviewstar.contracts.rag;

import java.util.List;

/**
 * RAG 题目召回请求。
 *
 * @param userId 当前用户 ID
 * @param bankIds 允许检索的题库 ID
 * @param query 检索文本
 * @param topK 返回数量
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public record RagRetrievalRequest(
        Long userId,
        List<Long> bankIds,
        String query,
        int topK) {
}
