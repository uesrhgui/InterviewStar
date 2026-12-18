package com.interviewstar.rag.rag;

import com.interviewstar.rag.common.exception.BusinessException;
import com.interviewstar.rag.common.exception.ErrorCode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 混合题目检索器，保留 Milvus、BM25、RRF 与 Rerank 流程，并在重排前后复核共享 MySQL 权限。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Slf4j
@Component
public class HybridQuestionRetriever {

    private final MilvusQuestionIndex milvusIndex;
    private final Bm25IndexManager bm25IndexManager;
    private final RRFusion rrFusion;
    private final Reranker reranker;
    private final RagQuestionAccessService accessService;
    private final IndexRebuildService rebuildService;

    /**
     * 创建混合检索器并注入只读权限复核服务。
     *
     * @param milvusIndex Milvus 索引
     * @param bm25IndexManager BM25 索引管理器
     * @param rrFusion RRF 融合算法
     * @param reranker 重排器
     * @param accessService 权限复核服务
     * @param rebuildService 全量重建服务
     */
    public HybridQuestionRetriever(MilvusQuestionIndex milvusIndex,
                                   Bm25IndexManager bm25IndexManager,
                                   RRFusion rrFusion,
                                   Reranker reranker,
                                   RagQuestionAccessService accessService,
                                   IndexRebuildService rebuildService) {
        this.milvusIndex = milvusIndex;
        this.bm25IndexManager = bm25IndexManager;
        this.rrFusion = rrFusion;
        this.reranker = reranker;
        this.accessService = accessService;
        this.rebuildService = rebuildService;
    }

    /**
     * 双路召回并复核当前权限；单路故障降级，双路故障或重建中返回明确状态。
     *
     * @param userId 当前用户 ID
     * @param bankIds 指定题库范围，仅允许收窄结果
     * @param query 查询文本
     * @param topK 返回数量，非正数时回退为 10
     * @return 经权限复核的候选结果
     */
    public List<RetrievedQuestion> retrieve(Long userId, List<Long> bankIds, String query, int topK) {
        if (rebuildService.isRebuilding()) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "INDEX_REBUILDING");
        }
        int limit = topK > 0 ? topK : 10;
        int candidateLimit = Math.max(limit, 10);
        List<QuestionIndexDocument> vectorResults = new ArrayList<>();
        List<QuestionIndexDocument> keywordResults = new ArrayList<>();
        boolean vectorAvailable = true;
        boolean keywordAvailable = true;
        try {
            vectorResults = new ArrayList<>(milvusIndex.search(userId, bankIds, query, candidateLimit));
        } catch (Exception exception) {
            vectorAvailable = false;
            log.warn("[RAG] Milvus 检索失败，降级使用 BM25: {}", exception.getMessage());
        }
        try {
            Set<Long> requestedBanks = normalizeBankIds(bankIds);
            int keywordLimit = requestedBanks.isEmpty() ? candidateLimit : Integer.MAX_VALUE;
            keywordResults = bm25IndexManager.retrieve(userId, query, keywordLimit).stream()
                    .filter(document -> requestedBanks.isEmpty()
                            || (document.getBankIds() != null
                            && document.getBankIds().stream().anyMatch(requestedBanks::contains)))
                    .limit(candidateLimit)
                    .collect(Collectors.toCollection(ArrayList::new));
        } catch (Exception exception) {
            keywordAvailable = false;
            log.warn("[RAG] BM25 检索失败，降级使用 Milvus: {}", exception.getMessage());
        }
        if (!vectorAvailable && !keywordAvailable) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "RAG检索不可用");
        }

        int fusionLimit = vectorResults.size() + keywordResults.size();
        List<QuestionIndexDocument> fused = rrFusion.fuse(List.of(vectorResults, keywordResults), fusionLimit);
        Map<Long, List<Long>> authorized = authorize(userId, bankIds, fused);
        List<QuestionIndexDocument> authorizedDocuments = fused.stream()
                .filter(document -> document.getQuestionId() != null
                        && authorized.containsKey(document.getQuestionId()))
                .toList();
        List<QuestionIndexDocument> reranked = reranker.rerank(query, authorizedDocuments, limit);
        if (reranked == null || reranked.isEmpty()) {
            reranked = authorizedDocuments;
        }

        Set<Long> vectorIds = questionIds(vectorResults);
        Set<Long> keywordIds = questionIds(keywordResults);
        Map<Long, List<Long>> authorizedAfterRerank = authorize(userId, bankIds, reranked);
        Map<Long, RetrievedQuestion> results = new LinkedHashMap<>();
        for (QuestionIndexDocument document : reranked) {
            Long questionId = document.getQuestionId();
            if (questionId != null
                    && authorizedAfterRerank.containsKey(questionId)
                    && authorized.containsKey(questionId)) {
                results.putIfAbsent(questionId, new RetrievedQuestion(
                        questionId, document.getScore(), resolveSource(questionId, vectorIds, keywordIds)));
            }
            if (results.size() >= limit) {
                break;
            }
        }
        return List.copyOf(results.values());
    }

    /**
     * 通过共享 MySQL 只读权限服务复核候选 ID，并按请求题库范围进一步收窄。
     *
     * @param userId 当前用户 ID
     * @param bankIds 请求题库范围
     * @param candidates 融合或重排后的候选文档
     * @return 最终允许返回的题目与题库归属映射
     */
    private Map<Long, List<Long>> authorize(Long userId, List<Long> bankIds,
                                            List<QuestionIndexDocument> candidates) {
        if (candidates.isEmpty()) {
            return Map.of();
        }
        List<Long> candidateIds = candidates.stream()
                .map(QuestionIndexDocument::getQuestionId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (candidateIds.isEmpty()) {
            return Map.of();
        }
        Set<Long> requestedBanks = normalizeBankIds(bankIds);
        return accessService.findAccessibleQuestionBanks(userId, candidateIds).entrySet().stream()
                .filter(entry -> requestedBanks.isEmpty()
                        || (entry.getValue() != null
                        && entry.getValue().stream().anyMatch(requestedBanks::contains)))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (left, right) -> left));
    }

    /**
     * 规范化请求题库 ID，忽略空值并去重。
     *
     * @param bankIds 原始题库 ID 列表
     * @return 规范化集合
     */
    private Set<Long> normalizeBankIds(List<Long> bankIds) {
        if (bankIds == null || bankIds.isEmpty()) {
            return Set.of();
        }
        return bankIds.stream().filter(Objects::nonNull).collect(Collectors.toSet());
    }

    /**
     * 提取文档中的有效题目 ID。
     *
     * @param documents 文档列表
     * @return 题目 ID 集合
     */
    private Set<Long> questionIds(List<QuestionIndexDocument> documents) {
        Set<Long> ids = new HashSet<>();
        for (QuestionIndexDocument document : documents) {
            if (document.getQuestionId() != null) {
                ids.add(document.getQuestionId());
            }
        }
        return ids;
    }

    /**
     * 根据双路原始召回结果确定题目来源。
     *
     * @param questionId 题目 ID
     * @param vectorIds Milvus 召回 ID 集合
     * @param keywordIds BM25 召回 ID 集合
     * @return milvus、bm25 或 hybrid
     */
    private String resolveSource(Long questionId, Set<Long> vectorIds, Set<Long> keywordIds) {
        boolean fromVector = vectorIds.contains(questionId);
        boolean fromKeyword = keywordIds.contains(questionId);
        if (fromVector && fromKeyword) {
            return "hybrid";
        }
        return fromVector ? "milvus" : "bm25";
    }
}
