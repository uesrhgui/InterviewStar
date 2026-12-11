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

import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor

/**
 * 面试运行状态，保存当前题号、难度、连续计数、问答历史与候选人画像。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public class InterviewState {

    @JsonProperty("session_id")
    private String sessionId;

    @JsonProperty("current_question")
    private int currentQuestion;

    @JsonProperty("total_questions")
    private int totalQuestions;

    @JsonProperty("current_difficulty")
    @Builder.Default
    private String currentDifficulty = "medium"; // easy/medium/hard

    @JsonProperty("consecutive_right")
    private int consecutiveRight;

    @JsonProperty("consecutive_wrong")
    private int consecutiveWrong;

    @JsonProperty("qa_history")
    @Builder.Default
    private List<QAPair> qaHistory = new ArrayList<>();

    @JsonProperty("candidate_profile")
    private String candidateProfile;
}
