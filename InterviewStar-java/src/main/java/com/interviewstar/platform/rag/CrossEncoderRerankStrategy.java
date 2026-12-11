package com.interviewstar.platform.rag;

import com.alibaba.cloud.ai.dashscope.rerank.DashScopeRerankOptions;
import com.alibaba.cloud.ai.document.DocumentWithScore;
import com.alibaba.cloud.ai.model.RerankModel;
import com.alibaba.cloud.ai.model.RerankRequest;
import com.alibaba.cloud.ai.model.RerankResponse;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Cross-Encoder 重排策略，保留旧 DashScope gte-rerank 调用、漏返补回和异常降级主体。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Slf4j
@Component
public class CrossEncoderRerankStrategy implements RerankStrategy {

    private final RerankModel rerankModel;
    private final String model;

    /**
     * 创建 DashScope Cross-Encoder 策略，模型不可用时保留原顺序降级。
     *
     * @param rerankModelProvider 重排模型提供器
     * @param model 重排模型名
     */
    public CrossEncoderRerankStrategy(
            ObjectProvider<RerankModel> rerankModelProvider,
            @Value("${platform.rag.reranker.cross-encoder-model:gte-rerank-v2}") String model) {
        this.rerankModel = rerankModelProvider.getIfAvailable();
        this.model = model;
    }

    /**
     * 返回 cross-encoder 策略标识。
     *
     * @return cross-encoder
     */
    @Override
    public String type() {
        return "cross-encoder";
    }

    /**
     * 使用专用重排模型排序，漏返补回并在失败时保持原始顺序。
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
        if (rerankModel == null) {
            log.warn("[Reranker:cross-encoder] DashScope RerankModel 不可用，返回原始顺序");
            return docs.subList(0, Math.min(topN, docs.size()));
        }
        try {
            Map<String, QuestionIndexDocument> documentMap = new HashMap<>();
            List<Document> input = new ArrayList<>(docs.size());
            for (int i = 0; i < docs.size(); i++) {
                QuestionIndexDocument document = docs.get(i);
                String id = document.getId() != null && !document.getId().isEmpty()
                        ? document.getId() : "doc_" + i;
                documentMap.put(id, document);
                input.add(Document.builder().id(id)
                        .text(document.getContent() != null ? document.getContent() : "").build());
            }
            RerankResponse response = rerankModel.call(new RerankRequest(query, input,
                    DashScopeRerankOptions.builder().model(model).topN(docs.size())
                            .returnDocuments(false).build()));
            List<QuestionIndexDocument> result = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (DocumentWithScore scored : response.getResults()) {
                String id = scored.getOutput().getId();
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
            log.warn("[Reranker:cross-encoder] 重排失败，返回原始顺序: {}", exception.getMessage());
            return docs.subList(0, Math.min(topN, docs.size()));
        }
    }
}
