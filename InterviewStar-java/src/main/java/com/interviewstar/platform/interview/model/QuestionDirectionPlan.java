/**
 * @author: 公众号：IT杨秀才
 * @doc: AI模拟面试官 - Java版（Spring AI Alibaba）
 */
package com.interviewstar.platform.interview.model;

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
 * 出题方向计划，保存完整候选方向集合。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public class QuestionDirectionPlan {
    private List<QuestionDirection> directions;
}
