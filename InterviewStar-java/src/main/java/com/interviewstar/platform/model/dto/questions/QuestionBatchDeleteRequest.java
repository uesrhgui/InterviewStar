package com.interviewstar.platform.model.dto.questions;

import java.io.Serializable;
import java.util.List;
import lombok.Data;

/**
 * 批量删除题目请求，保留旧 questionIdList 请求字段。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class QuestionBatchDeleteRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    private List<Long> questionIdList;
}
