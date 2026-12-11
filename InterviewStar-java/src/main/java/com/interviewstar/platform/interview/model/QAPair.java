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

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor

/**
 * 面试问答记录模型，关联原题、回答、评分与追问使用情况。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public class QAPair {

    private PlannedQuestion question;

    @JsonProperty("user_answer")
    private String userAnswer;

    private double score;
    private String feedback;

    @JsonProperty("follow_up_used")
    private boolean followUpUsed;
}
