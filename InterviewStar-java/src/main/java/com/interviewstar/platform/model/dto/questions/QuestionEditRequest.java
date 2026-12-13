package com.interviewstar.platform.model.dto.questions;

import java.io.Serializable;
import java.util.List;
import lombok.Data;

/**
 * 用户编辑题目请求，保留旧接口字段并支持新题型、难度和技能标签。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class QuestionEditRequest implements Serializable {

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
