package com.interviewstar.interview.model.dto.questions;

import java.util.List;
import lombok.Data;

/**
 * AI 只读题目数据传输对象，包含面试检索所需内容、归属和题库范围。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class QuestionDTO {

    private Long id;

    private String title;

    private String content;

    private String answer;

    private List<String> tags;

    private List<String> skills;

    private String questionType;

    private String difficulty;

    private String ownerType;

    private Long ownerId;

    private Boolean memberOnly;

    private List<Long> bankIds;

    private String contentHash;
}
