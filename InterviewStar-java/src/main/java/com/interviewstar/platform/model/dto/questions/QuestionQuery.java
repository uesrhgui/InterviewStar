package com.interviewstar.platform.model.dto.questions;

import com.interviewstar.platform.common.page.PageRequest;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * AI 只读题目查询条件，支持关键词、可访问题库范围和分页。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class QuestionQuery extends PageRequest {

    private String keyword;

    private List<Long> bankIds;
}
