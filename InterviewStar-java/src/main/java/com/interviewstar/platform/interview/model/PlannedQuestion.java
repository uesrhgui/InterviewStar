package com.interviewstar.platform.interview.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 候选面试题模型，保留旧题型、难度、技能、追问、参考答案和来源字段。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlannedQuestion {

    private String id;
    private String content;
    private String type;
    private String difficulty;
    private List<String> skills;

    @JsonProperty("follow_ups")
    private List<String> followUps;

    private String reference;
    private String source;
}
