/**
 * @author: 公众号：IT杨秀才
 * @doc: AI模拟面试官 - Java版（Spring AI Alibaba）
 */
package com.interviewstar.platform.interview.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor

/**
 * JD 结构化分析结果，保存岗位、技能、职责和重点方向。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public class JDAnalysis {

    @JsonProperty("raw_jd")
    private String rawJD;

    private String position;
    private String company;

    @JsonProperty("required_skills")
    private List<SkillItem> requiredSkills;

    @JsonProperty("preferred_skills")
    private List<SkillItem> preferredSkills;

    @JsonProperty("experience_level")
    private String experienceLevel;       // junior/mid/senior

    private List<String> responsibilities;

    @JsonProperty("key_topics")
    private List<String> keyTopics;

    private Map<String, String> extra;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor

/**
 * JD 技能项，保存名称、分类和重要程度。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
    public static class SkillItem {
        private String name;
        private String category;    // language/framework/database/cloud/other
        private String importance;  // must/preferred
    }
}
