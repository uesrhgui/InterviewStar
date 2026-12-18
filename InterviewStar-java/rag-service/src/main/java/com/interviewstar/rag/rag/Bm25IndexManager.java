package com.interviewstar.rag.rag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * BM25 索引管理器，复用官方共享索引、按用户隔离、幂等更新与全量替换约定。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Component
public class Bm25IndexManager {

    private static final String OFFICIAL_KEY = "OFFICIAL";
    private static final String USER_KEY_PREFIX = "USER:";

    private volatile Map<String, BM25Retriever> retrievers = new ConcurrentHashMap<>();

    /**
     * 创建使用旧默认分词和评分规则的 BM25 管理器。
     */
    public Bm25IndexManager() {
    }

    /**
     * 按稳定题目 ID 幂等写入文档，归属变化时先移除旧索引副本。
     *
     * @param document 题目索引文档
     */
    public synchronized void upsert(QuestionIndexDocument document) {
        delete(document.getQuestionId());
        String key = indexKey(document.getOwnerType(), document.getOwnerId());
        BM25Retriever retriever = retrievers.computeIfAbsent(key,
                ignored -> new BM25Retriever(Integer.MAX_VALUE));
        List<QuestionIndexDocument> documents = retriever.getDocuments();
        documents.add(copyWithoutScore(document));
        retriever.indexDocuments(documents);
    }

    /**
     * 从官方和全部个人索引中幂等删除指定题目。
     *
     * @param questionId 题目 ID
     */
    public synchronized void delete(Long questionId) {
        for (BM25Retriever retriever : retrievers.values()) {
            List<QuestionIndexDocument> documents = retriever.getDocuments();
            boolean removed = documents.removeIf(document -> questionId.equals(document.getQuestionId()));
            if (removed) {
                retriever.indexDocuments(documents);
            }
        }
    }

    /**
     * 以 MySQL 当前可见文档集合原子替换全部 BM25 索引，清除历史残留。
     *
     * @param documents 当前有效文档
     */
    public synchronized void replaceAll(List<QuestionIndexDocument> documents) {
        Map<Long, QuestionIndexDocument> deduplicated = new LinkedHashMap<>();
        if (documents != null) {
            for (QuestionIndexDocument document : documents) {
                deduplicated.put(document.getQuestionId(), copyWithoutScore(document));
            }
        }
        Map<String, List<QuestionIndexDocument>> grouped = new LinkedHashMap<>();
        for (QuestionIndexDocument document : deduplicated.values()) {
            grouped.computeIfAbsent(indexKey(document.getOwnerType(), document.getOwnerId()),
                    ignored -> new ArrayList<>()).add(document);
        }
        Map<String, BM25Retriever> replacements = new ConcurrentHashMap<>();
        grouped.forEach((key, values) -> {
            BM25Retriever retriever = new BM25Retriever(Integer.MAX_VALUE);
            retriever.indexDocuments(values);
            replacements.put(key, retriever);
        });
        this.retrievers = replacements;
    }

    /**
     * 检索官方共享索引和当前用户个人索引，并按 BM25 分数合并截断。
     *
     * @param userId 当前用户 ID，为空时仅检索官方索引
     * @param query 查询文本
     * @param topK 返回条数，非正数时使用默认值 10
     * @return 合并后的关键词召回结果
     */
    public List<QuestionIndexDocument> retrieve(Long userId, String query, int topK) {
        int limit = topK > 0 ? topK : 10;
        Map<String, BM25Retriever> snapshot = retrievers;
        Map<Long, QuestionIndexDocument> merged = new LinkedHashMap<>();
        mergeResults(merged, snapshot.get(OFFICIAL_KEY), query);
        if (userId != null) {
            mergeResults(merged, snapshot.get(USER_KEY_PREFIX + userId), query);
        }
        return merged.values().stream()
                .sorted(Comparator.comparingDouble(Bm25IndexManager::bm25Score).reversed()
                        .thenComparing(QuestionIndexDocument::getId))
                .limit(limit)
                .toList();
    }

    /**
     * 合并一路召回并按题目 ID 去重，保留较高分文档。
     *
     * @param merged 合并结果
     * @param retriever 当前索引
     * @param query 查询文本
     */
    private void mergeResults(Map<Long, QuestionIndexDocument> merged, BM25Retriever retriever, String query) {
        if (retriever == null) {
            return;
        }
        for (QuestionIndexDocument document : retriever.retrieve(query)) {
            merged.merge(document.getQuestionId(), document,
                    (left, right) -> bm25Score(left) >= bm25Score(right) ? left : right);
        }
    }

    /**
     * 计算索引隔离键。
     *
     * @param ownerType 归属类型
     * @param ownerId 所有者 ID
     * @return 官方共享键或用户隔离键
     */
    private String indexKey(String ownerType, Long ownerId) {
        if ("SYSTEM".equals(ownerType)) {
            return OFFICIAL_KEY;
        }
        if ("USER".equals(ownerType) && ownerId != null) {
            return USER_KEY_PREFIX + ownerId;
        }
        throw new IllegalArgumentException("题目索引归属不完整");
    }

    /**
     * 移除历史召回分数，避免重索引时累积临时元数据。
     *
     * @param document 原文档
     * @return 无召回分数副本
     */
    private QuestionIndexDocument copyWithoutScore(QuestionIndexDocument document) {
        Map<String, Object> metadata = document.getMetadata() == null
                ? new LinkedHashMap<>() : new LinkedHashMap<>(document.getMetadata());
        metadata.remove("_bm25_score");
        metadata.remove("_rrf_score");
        return document.toBuilder().metadata(metadata).score(0F).build();
    }

    /**
     * 读取文档的 BM25 分数。
     *
     * @param document 文档
     * @return 分数
     */
    private static double bm25Score(QuestionIndexDocument document) {
        if (document.getMetadata() != null
                && document.getMetadata().get("_bm25_score") instanceof Number number) {
            return number.doubleValue();
        }
        return document.getScore();
    }
}
