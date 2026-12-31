package com.interviewstar.content.model.vo.practice;

import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 单题刷题状态摘要视图（不含大段笔记正文，用于题库列表批量投影）。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class QuestionPracticeStateVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long questionId;

    private Boolean favorited;

    private Boolean mistake;

    private String mastery;

    private Boolean hasNote;

    private LocalDateTime updatedAt;
}
