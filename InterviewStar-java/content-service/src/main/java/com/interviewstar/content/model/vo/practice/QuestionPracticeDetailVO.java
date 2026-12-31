package com.interviewstar.content.model.vo.practice;

import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 单题完整练习状态与个人 Markdown 笔记详情视图。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class QuestionPracticeDetailVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long questionId;

    private Boolean favorited;

    private Boolean mistake;

    private String mastery;

    private Boolean hasNote;

    private String noteContent;

    private LocalDateTime updatedAt;
}
