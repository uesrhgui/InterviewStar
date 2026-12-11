/**
 * @author: 公众号：IT杨秀才
 * @doc: AI模拟面试官 - Java版（Spring AI Alibaba）
 */
package com.interviewstar.platform.interview.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor

/**
 * 出题方向模型，保存主题、题型、难度、检索词、技能与简历上下文。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public class QuestionDirection {

    private String topic;
    private String type;        // basic/experience/design
    private String difficulty;  // easy/medium/hard

    @JsonProperty("search_query")
    private String searchQuery;

    private List<String> skills;
    private String context;     // 简历中相关上下文（experience 类必填）
}
