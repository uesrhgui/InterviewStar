package com.interviewstar.platform.model.dto.questions;

import java.io.Serializable;
import lombok.Data;

/**
 * 更新题库题目关系请求，保留旧关系主键与两端外键字段。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class QuestionBankQuestionUpdateRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private Long questionBankId;

    private Long questionId;
}
