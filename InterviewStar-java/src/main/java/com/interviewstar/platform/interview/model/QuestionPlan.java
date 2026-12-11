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
 * 面试题计划，保存题目总数、题型分布与候选题集合。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public class QuestionPlan {

    @JsonProperty("total_questions")
    private int totalQuestions;

    private QuestionDistrib distribution;
    private List<PlannedQuestion> questions;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor

/**
 * 题型数量分布，保存基础、经历和设计题数量。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
    public static class QuestionDistrib {
        private int basic;
        private int experience;
        private int design;
    }
}
