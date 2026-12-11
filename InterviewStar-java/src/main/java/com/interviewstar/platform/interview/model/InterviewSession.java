package com.interviewstar.platform.interview.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.interviewstar.platform.common.persistence.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 面试会话实体，映射统一 MySQL 事实表及状态、模型版本、题库范围和保留期限。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("interview_session")
public class InterviewSession extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String jdText;
    private String resumeText;
    private String position;
    private String status;
    private String selectedBankIdsJson;
    private String candidateProfile;
    private String errorCode;
    private String modelName;
    private String promptVersion;
    private LocalDateTime retentionExpiresAt;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
}
