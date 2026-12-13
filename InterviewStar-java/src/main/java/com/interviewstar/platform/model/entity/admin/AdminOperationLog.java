package com.interviewstar.platform.model.entity.admin;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 管理员操作日志实体，保存操作者、资源、请求、结果和链路快照。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@TableName("admin_operation_log")
public class AdminOperationLog implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long adminId;

    private String adminAccount;

    private String action;

    private String resourceType;

    private String resourceId;

    private String description;

    private String requestMethod;

    private String requestPath;

    private String resultStatus;

    private String errorMessage;

    private Long durationMs;

    private String ipAddress;

    private String userAgent;

    private String traceId;

    private LocalDateTime createdAt;
}
