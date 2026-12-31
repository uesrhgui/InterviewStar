package com.interviewstar.content.model.dto.practice;

import jakarta.validation.constraints.Size;
import java.io.Serializable;
import lombok.Data;

/**
 * 单题练习状态、收藏错题标记与个人 Markdown 笔记幂等部分更新请求。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class QuestionPracticeUpdateRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    private Boolean favorited;

    private Boolean mistake;

    private String mastery;

    @Size(max = 20000, message = "个人刷题笔记不能超过 20000 个字符")
    private String noteContent;
}
