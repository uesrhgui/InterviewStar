package com.interviewstar.platform.rag;

import java.util.List;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 题目索引文档，统一承载 Milvus 与 BM25 所需的内容、权限元数据和召回分数。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class QuestionIndexDocument {

    private String id;

    private Long questionId;

    private String title;

    private String content;

    private String answer;

    private String questionType;

    private String difficulty;

    private List<String> tags;

    private List<String> skills;

    private String ownerType;

    private Long ownerId;

    private String visibility;

    private List<Long> bankIds;

    private String contentHash;

    private Map<String, Object> metadata;

    private float score;
}
