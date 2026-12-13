package com.interviewstar.platform.model.dto.questions;

import java.io.Serializable;
import java.util.List;
import lombok.Data;

/**
 * 创建题目请求，保留旧标题、内容、标签和答案字段并补充结构化面试属性。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class QuestionAddRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    private String title;

    private String content;

    private List<String> tags;

    private List<String> skills;

    private String answer;

    private String questionType;

    private String difficulty;

    private Boolean memberOnly;
}
