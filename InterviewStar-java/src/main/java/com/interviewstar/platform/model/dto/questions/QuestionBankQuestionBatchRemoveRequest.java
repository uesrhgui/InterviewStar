package com.interviewstar.platform.model.dto.questions;

import java.io.Serializable;
import java.util.List;
import lombok.Data;

/**
 * 批量从题库移除题目请求，保留旧题库标识和题目 ID 列表。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class QuestionBankQuestionBatchRemoveRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long questionBankId;

    private List<Long> questionIdList;
}
