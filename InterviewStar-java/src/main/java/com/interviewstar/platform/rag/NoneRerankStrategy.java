package com.interviewstar.platform.rag;

import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 不重排策略，保留旧原始顺序截断行为，供离线 A/B 对照使用。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Component
public class NoneRerankStrategy implements RerankStrategy {

    /**
     * 返回 none 策略标识。
     *
     * @return none
     */
    @Override
    public String type() {
        return "none";
    }

    /**
     * 保持原始顺序并截断到 topN。
     *
     * @param query 查询文本
     * @param docs 候选文档
     * @param topN 返回数量
     * @return 原始顺序结果
     */
    @Override
    public List<QuestionIndexDocument> rerank(String query, List<QuestionIndexDocument> docs, int topN) {
        if (docs == null) {
            return null;
        }
        return docs.size() > topN ? new ArrayList<>(docs.subList(0, topN)) : docs;
    }
}
