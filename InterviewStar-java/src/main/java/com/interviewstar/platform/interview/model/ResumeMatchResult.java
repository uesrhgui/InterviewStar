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

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor

/**
 * 简历匹配结果，保存总分、逐项技能匹配、优势短板与关注方向。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public class ResumeMatchResult {

    @JsonProperty("overall_score")
    private double overallScore;

    @JsonProperty("skill_match")
    private List<SkillMatch> skillMatch;

    private List<String> strengths;
    private List<String> weaknesses;

    @JsonProperty("focus_areas")
    private List<String> focusAreas;

    @JsonProperty("resume_gaps")
    private List<String> resumeGaps;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor

/**
 * 单项技能匹配结果，保存是否必需、匹配状态、分数和证据。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
    public static class SkillMatch {
        @JsonProperty("skill_name")
        private String skillName;

        private boolean required;
        private boolean matched;

        @JsonProperty("match_score")
        private double matchScore;

        private String evidence;
    }
}
