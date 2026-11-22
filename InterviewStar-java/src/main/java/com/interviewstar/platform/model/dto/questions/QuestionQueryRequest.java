package com.interviewstar.platform.model.dto.questions;

import com.interviewstar.platform.common.page.PageRequest;
import java.io.Serializable;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 查询题目请求，保留旧多字段检索、题库过滤和创建人过滤条件。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class QuestionQueryRequest extends PageRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private Long notId;

    private String searchText;

    private String title;

    private String content;

    private List<String> tags;

    private String answer;

    private Long questionBankId;

    private Long userId;

    private String questionType;

    private String difficulty;

    private String ownerType;

    private Long ownerId;
}
