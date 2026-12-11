package com.interviewstar.platform.rag;

import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 重排器统一入口，保留旧按配置选择 cross-encoder、llm 或 none 策略的分派逻辑。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Slf4j
@Component
public class Reranker {

    private final RerankStrategy strategy;
    private final int topK = 10;

    /**
     * 按配置选择重排策略，未知类型按旧行为回退到 llm。
     *
     * @param strategies 可用策略
     * @param type 配置的策略类型
     */
    public Reranker(List<RerankStrategy> strategies,
                    @Value("${platform.rag.reranker.type:cross-encoder}") String type) {
        this.strategy = strategies.stream()
                .filter(candidate -> candidate.type().equalsIgnoreCase(type))
                .findFirst()
                .orElseGet(() -> {
                    RerankStrategy fallback = strategies.stream()
                            .filter(candidate -> "llm".equals(candidate.type()))
                            .findFirst()
                            .orElse(strategies.get(0));
                    log.warn("[Reranker] 未知 rerank 类型 '{}'，回退到 '{}'", type, fallback.type());
                    return fallback;
                });
        log.info("[Reranker] 启用 rerank 策略: {}", strategy.type());
    }

    /**
     * 使用旧默认 topK=10 重排候选文档。
     *
     * @param query 查询文本
     * @param docs 候选文档
     * @return 重排结果
     */
    public List<QuestionIndexDocument> rerank(String query, List<QuestionIndexDocument> docs) {
        return rerank(query, docs, topK);
    }

    /**
     * 重排候选文档并返回前 topN 条。
     *
     * @param query 查询文本
     * @param docs 候选文档
     * @param topN 返回数量
     * @return 重排结果
     */
    public List<QuestionIndexDocument> rerank(String query, List<QuestionIndexDocument> docs, int topN) {
        return strategy.rerank(query, docs, topN);
    }

    /**
     * 返回当前生效的策略类型。
     *
     * @return 策略类型
     */
    public String activeType() {
        return strategy.type();
    }
}
