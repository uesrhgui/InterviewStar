package com.interviewstar.platform.model.dto.questions;

import com.interviewstar.platform.common.page.PageRequest;
import java.io.Serializable;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 查询题库请求，保留旧检索条件、创建人条件和关联题目分页选项。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class QuestionBankQueryRequest extends PageRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private Long notId;

    private String searchText;

    private String title;

    private String description;

    private String picture;

    private Long userId;

    private boolean needQueryQuestionList;

    private String ownerType;

    private Long ownerId;

    private String visibility;

    private String status;
}
