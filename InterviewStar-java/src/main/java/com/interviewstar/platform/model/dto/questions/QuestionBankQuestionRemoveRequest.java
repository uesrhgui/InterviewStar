package com.interviewstar.platform.model.dto.questions;

import java.io.Serializable;
import lombok.Data;

/**
 * 移除单条题库题目关系请求，保留旧题库与题目标识字段。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class QuestionBankQuestionRemoveRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long questionBankId;

    private Long questionId;
}
