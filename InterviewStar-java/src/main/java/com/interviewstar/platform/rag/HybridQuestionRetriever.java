package com.interviewstar.platform.rag;

import com.interviewstar.platform.common.exception.BusinessException;
import com.interviewstar.platform.common.exception.ErrorCode;
import com.interviewstar.platform.model.dto.questions.QuestionDTO;
import com.interviewstar.platform.service.questions.QuestionQueryFacade;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 混合题目检索器，复用旧 Milvus、BM25、RRF 与 Rerank 流程，并在重排前后执行 MySQL 权限收窄。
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
    private final QuestionQueryFacade questionQueryFacade;
    private final IndexRebuildService rebuildService;

    /**
     * 创建混合检索器并注入既有只读题库门面。
     *
     * @param milvusIndex Milvus 索引
     * @param bm25IndexManager BM25 索引管理器
     * @param rrFusion RRF 融合算法
     * @param reranker 重排器
     * @param questionQueryFacade 题库只读门面
     * @param rebuildService 全量重建服务
     */
    public HybridQuestionRetriever(MilvusQuestionIndex milvusIndex,
                                   Bm25IndexManager bm25IndexManager,
                                   RRFusion rrFusion,
                                   Reranker reranker,
                                   QuestionQueryFacade questionQueryFacade,
                                   IndexRebuildService rebuildService) {
        this.milvusIndex = milvusIndex;
        this.bm25IndexManager = bm25IndexManager;
        this.rrFusion = rrFusion;
        this.reranker = reranker;
        this.questionQueryFacade = questionQueryFacade;
        this.rebuildService = rebuildService;
    }

    /**
     * 双路召回并按 MySQL 当前权限返回题目；单路故障降级，双路故障或重建中返回明确状态。
     *
     * @param userId 当前用户 ID
     * @param bankIds 指定题库范围，仅允许收窄结果
     * @param query 查询文本
     * @param topK 返回数量，非正数时回退为 10
     * @return 经权限复核的检索结果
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
            int keywordLimit = bankIds == null || bankIds.isEmpty() ? candidateLimit : Integer.MAX_VALUE;
            Set<Long> requestedBanks = bankIds == null ? Set.of() : Set.copyOf(bankIds);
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
        Map<Long, QuestionDTO> authorized = authorize(userId, bankIds, fused);
        List<QuestionIndexDocument> authorizedDocuments = fused.stream()
                .filter(document -> authorized.containsKey(document.getQuestionId()))
                .toList();
        List<QuestionIndexDocument> reranked = reranker.rerank(query, authorizedDocuments, limit);
        if (reranked == null || reranked.isEmpty()) {
            reranked = authorizedDocuments;
        }

        Map<Long, QuestionDTO> authorizedAfterRerank = authorize(userId, bankIds, reranked);
        Map<Long, RetrievedQuestion> results = new LinkedHashMap<>();
        for (QuestionIndexDocument document : reranked) {
            QuestionDTO question = authorizedAfterRerank.get(document.getQuestionId());
            if (question != null && authorized.containsKey(document.getQuestionId())) {
                results.putIfAbsent(question.getId(), RetrievedQuestion.builder()
                        .question(question)
                        .score(document.getScore())
                        .build());
            }
            if (results.size() >= limit) {
                break;
            }
        }
        return List.copyOf(results.values());
    }

    /**
     * 通过既有 MySQL 只读门面复核候选 ID，并按请求题库范围进一步收窄。
     *
     * @param userId 当前用户 ID
     * @param bankIds 请求题库范围
     * @param candidates 融合候选文档
     * @return 最终允许进入重排和结果的题目映射
     */
    private Map<Long, QuestionDTO> authorize(Long userId, List<Long> bankIds,
                                             List<QuestionIndexDocument> candidates) {
        if (candidates.isEmpty()) {
            return Map.of();
        }
        List<Long> candidateIds = candidates.stream().map(QuestionIndexDocument::getQuestionId).toList();
        Set<Long> requestedBanks = bankIds == null ? Set.of() : Set.copyOf(bankIds);
        return questionQueryFacade.findAccessible(userId, candidateIds).stream()
                .filter(question -> requestedBanks.isEmpty()
                        || (question.getBankIds() != null && question.getBankIds().stream().anyMatch(requestedBanks::contains)))
                .collect(Collectors.toMap(QuestionDTO::getId, Function.identity(), (left, right) -> left));
    }
}
