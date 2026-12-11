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
 * 简历结构化模型，保存原文、教育、工作经历、技能和项目。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public class Resume {

    @JsonProperty("raw_text")
    private String rawText;

    private String name;
    private List<Education> education;
    private List<WorkExp> experience;
    private List<String> skills;
    private List<Project> projects;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor

/**
 * 教育经历模型，保存学校、学位、专业与年份。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
    public static class Education {
        private String school;
        private String degree;  // bachelor/master/phd
        private String major;
        private String year;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor

/**
 * 工作经历模型，保存公司、职位、时间、描述与技术栈。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
    public static class WorkExp {
        private String company;
        private String title;
        private String duration;
        private String description;

        @JsonProperty("tech_stack")
        private List<String> techStack;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor

/**
 * 项目经历模型，保存名称、角色、描述、技术栈与亮点。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
    public static class Project {
        private String name;
        private String role;
        private String description;

        @JsonProperty("tech_stack")
        private List<String> techStack;

        private List<String> highlights;
    }
}
