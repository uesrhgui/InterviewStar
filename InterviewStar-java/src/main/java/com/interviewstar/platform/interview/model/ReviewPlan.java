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

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor

/**
 * 复习计划模型，保存薄弱领域、学习计划和真实推荐资源。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public class ReviewPlan {

    @JsonProperty("session_id")
    private String sessionId;

    @JsonProperty("weak_areas")
    private List<WeakArea> weakAreas;

    @JsonProperty("study_plan")
    private List<StudyItem> studyPlan;

    private List<Resource> resources;

    @JsonProperty("created_at")
    private LocalDateTime createdAt;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor

/**
 * 薄弱领域及其分数、优先级。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
    public static class WeakArea {
        private String topic;
        private double score;
        private String priority;  // high/medium/low
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor

/**
 * 学习主题、目标、行动和预估时间。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
    public static class StudyItem {
        private String topic;
        private String objective;
        private List<String> actions;

        @JsonProperty("time_estimate")
        private String timeEstimate;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor

/**
 * 书籍、文档、视频或 GitHub 仓库推荐资源。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
    public static class Resource {
        private String title;
        private String type;  // article/video/repo/book
        private String url;
        private String desc;
    }
}
