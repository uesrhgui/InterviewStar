package com.interviewstar.platform.model.dto.questions;

import com.interviewstar.platform.common.page.PageRequest;
import java.io.Serializable;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 查询题库题目关系请求，保留旧关系、题库、题目和创建人查询条件。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class QuestionBankQuestionQueryRequest extends PageRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private Long notId;

    private Long questionBankId;

    private Long questionId;

    private Long userId;
}
