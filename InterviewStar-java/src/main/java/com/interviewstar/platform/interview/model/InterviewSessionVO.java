package com.interviewstar.platform.interview.model;

import java.time.LocalDateTime;
import java.util.List;
import lombok.Data;

/**
 * 当次面试会话视图，仅暴露状态与元数据，不包含原始 JD、简历或候选人画像。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class InterviewSessionVO {

    private Long id;
    private Long userId;
    private String position;
    private String status;
    private List<Long> selectedBankIds;
    private String errorCode;
    private String modelName;
    private String promptVersion;
    private LocalDateTime createdAt;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
}
