package com.interviewstar.platform.rag;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * RRF 融合算法，保留 InterviewAgent 的 k=60 倒数排名融合与按文档 ID 去重主体。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Component
public class RRFusion {

    private static final int RRF_CONSTANT = 60;

    /**
     * 融合多路召回结果，保留完整权限元数据并写入 RRF 分数。
     *
     * @param allResults 每一路检索结果
     * @param topK 最终返回数量，非正数时回退为 10
     * @return 按融合分数降序排列的去重文档
     */
    public List<QuestionIndexDocument> fuse(List<List<QuestionIndexDocument>> allResults, int topK) {
        int limit = topK > 0 ? topK : 10;
        Map<String, Double> scoreMap = new HashMap<>();
        Map<String, QuestionIndexDocument> documentMap = new HashMap<>();
        for (List<QuestionIndexDocument> results : allResults) {
            if (results == null) {
                continue;
            }
            for (int rank = 0; rank < results.size(); rank++) {
                QuestionIndexDocument document = results.get(rank);
                String id = documentId(document);
                scoreMap.merge(id, 1.0 / (RRF_CONSTANT + rank + 1), Double::sum);
                documentMap.put(id, document);
            }
        }
        List<Map.Entry<String, Double>> ranked = new ArrayList<>(scoreMap.entrySet());
        ranked.sort((left, right) -> Double.compare(right.getValue(), left.getValue()));
        List<QuestionIndexDocument> results = new ArrayList<>(Math.min(limit, ranked.size()));
        for (int i = 0; i < Math.min(limit, ranked.size()); i++) {
            Map.Entry<String, Double> entry = ranked.get(i);
            QuestionIndexDocument document = documentMap.get(entry.getKey());
            Map<String, Object> metadata = document.getMetadata() == null
                    ? new HashMap<>() : new HashMap<>(document.getMetadata());
            metadata.put("_rrf_score", entry.getValue());
            results.add(document.toBuilder().metadata(metadata).score(entry.getValue().floatValue()).build());
        }
        return results;
    }

    /**
     * 按旧逻辑优先使用稳定文档 ID，缺失时回退到内容前缀。
     *
     * @param document 文档
     * @return 去重键
     */
    private String documentId(QuestionIndexDocument document) {
        if (document.getId() != null && !document.getId().isEmpty()) {
            return document.getId();
        }
        String content = document.getContent();
        if (content != null && content.length() > 100) {
            return content.substring(0, 100);
        }
        return content != null ? content : "";
    }
}
