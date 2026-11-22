package com.interviewstar.platform.model.dto.questions;

import java.io.Serializable;
import java.util.List;
import lombok.Data;

/**
 * 批量添加题目到题库请求，保留旧题库标识和题目 ID 列表。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class QuestionBankQuestionBatchAddRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long questionBankId;

    private List<Long> questionIdList;
}
