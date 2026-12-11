package com.interviewstar.platform.rag;

import com.interviewstar.platform.model.dto.questions.QuestionDTO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 混合检索结果，包含经 MySQL 权限复核后的只读题目和最终融合排序分数。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RetrievedQuestion {

    private QuestionDTO question;

    private float score;
}
