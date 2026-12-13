package com.interviewstar.platform.model.vo.admin;

import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 管理员操作日志视图，供操作日志列表和系统总览最近动态展示。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class AdminOperationLogVO implements Serializable {

    private static final long serialVersionUID = 1L;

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
