package com.interviewstar.platform.rag;

import java.util.List;

/**
 * Rerank 重排策略，保留旧 cross-encoder、llm、none 三种实现和漏返补回约定。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface RerankStrategy {

    /**
     * 返回与 platform.rag.reranker.type 对应的策略标识。
     *
     * @return 策略标识
     */
    String type();

    /**
     * 对候选文档重排并截取前 topN 条，模型漏返的文档按原顺序补回。
     *
     * @param query 查询文本
     * @param docs 已经权限过滤的候选文档
     * @param topN 返回数量
     * @return 重排后的候选文档
     */
    List<QuestionIndexDocument> rerank(String query, List<QuestionIndexDocument> docs, int topN);
}
