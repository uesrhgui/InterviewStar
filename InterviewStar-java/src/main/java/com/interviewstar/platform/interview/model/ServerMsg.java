package com.interviewstar.platform.interview.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * WebSocket 服务端消息，保留旧事件字段并增加 interviewId 与真实评分状态。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ServerMsg {
    private String type;
    private String content;
    private String stage;
    private String message;
    @JsonProperty("question_num")
    private Integer questionNum;
    private Double score;
    private String feedback;
    @JsonProperty("key_points_hit")
    private List<String> keyPointsHit;
    @JsonProperty("key_points_missed")
    private List<String> keyPointsMissed;
    private Long interviewId;
    private String scoreStatus;
    private Integer current;
    private Integer total;
}
