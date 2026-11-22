package com.interviewstar.platform.model.dto.questions;

import java.io.Serializable;
import lombok.Data;

/**
 * 创建题库题目关系请求，保留旧 questionBankId 与 questionId 字段。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class QuestionBankQuestionAddRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long questionBankId;

    private Long questionId;
}
