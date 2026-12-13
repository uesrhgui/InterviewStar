package com.interviewstar.platform.model.dto.questions;

import java.io.Serializable;
import java.util.List;
import lombok.Data;

/**
 * 管理员更新题目请求，沿用旧更新契约并映射当前结构化题目字段。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class QuestionUpdateRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String title;

    private String content;

    private List<String> tags;

    private List<String> skills;

    private String answer;

    private String questionType;

    private String difficulty;

    private Boolean memberOnly;
}
