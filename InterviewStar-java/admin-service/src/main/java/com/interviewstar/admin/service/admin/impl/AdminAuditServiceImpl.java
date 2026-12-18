package com.interviewstar.admin.service.admin.impl;

import com.interviewstar.admin.common.exception.ErrorCode;
import com.interviewstar.admin.common.exception.ThrowUtils;
import com.interviewstar.admin.common.trace.TraceContext;
import com.interviewstar.admin.model.entity.admin.AdminOperationLog;
import com.interviewstar.admin.service.admin.AdminAuditService;
import com.interviewstar.admin.service.admin.AdminOperationLogService;
import com.interviewstar.contracts.admin.AdminOperationEventDTO;
import java.time.LocalDateTime;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 管理员审计事件接入实现，负责参数校验、字段截断、时区转换与日志落库。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class AdminAuditServiceImpl implements AdminAuditService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final int MAX_ADMIN_ACCOUNT = 64;
    private static final int MAX_ACTION = 32;
    private static final int MAX_RESOURCE_TYPE = 32;
    private static final int MAX_RESOURCE_ID = 64;
    private static final int MAX_DESCRIPTION = 512;
    private static final int MAX_REQUEST_METHOD = 16;
    private static final int MAX_REQUEST_PATH = 512;
    private static final int MAX_ERROR_MESSAGE = 512;
    private static final int MAX_IP_ADDRESS = 64;
    private static final int MAX_USER_AGENT = 512;
    private static final int MAX_TRACE_ID = 64;

    private final AdminOperationLogService operationLogService;

    /**
     * 校验并写入一条管理员操作审计事件，时间统一转换为业务时区。
     *
     * @param event 审计事件契约
     */
    @Override
    public void record(AdminOperationEventDTO event) {
        ThrowUtils.throwIf(event == null || event.adminId() == null
                || !StringUtils.hasText(event.adminAccount())
                || !StringUtils.hasText(event.action())
                || !StringUtils.hasText(event.resourceType())
                || !StringUtils.hasText(event.description())
                || !StringUtils.hasText(event.requestMethod())
                || !StringUtils.hasText(event.requestPath()), ErrorCode.PARAMS_ERROR,
                "审计事件缺少必填字段");
        ThrowUtils.throwIf(!"SUCCESS".equals(event.resultStatus()) && !"FAILED".equals(event.resultStatus()),
                ErrorCode.PARAMS_ERROR, "审计结果状态无效");

        AdminOperationLog log = new AdminOperationLog();
        log.setAdminId(event.adminId());
        log.setAdminAccount(truncate(event.adminAccount(), MAX_ADMIN_ACCOUNT));
        log.setAction(truncate(event.action(), MAX_ACTION));
        log.setResourceType(truncate(event.resourceType(), MAX_RESOURCE_TYPE));
        log.setResourceId(truncate(event.resourceId(), MAX_RESOURCE_ID));
        log.setDescription(truncate(event.description(), MAX_DESCRIPTION));
        log.setRequestMethod(truncate(event.requestMethod(), MAX_REQUEST_METHOD));
        log.setRequestPath(truncate(event.requestPath(), MAX_REQUEST_PATH));
        log.setResultStatus(event.resultStatus());
        log.setErrorMessage(truncate(event.errorMessage(), MAX_ERROR_MESSAGE));
        log.setDurationMs(Math.max(0L, event.durationMs()));
        log.setIpAddress(truncate(event.ipAddress(), MAX_IP_ADDRESS));
        log.setUserAgent(truncate(event.userAgent(), MAX_USER_AGENT));
        String traceId = StringUtils.hasText(event.traceId()) ? event.traceId() : TraceContext.currentOrNew();
        log.setTraceId(truncate(traceId, MAX_TRACE_ID));
        log.setCreatedAt(event.createdAt() == null
                ? LocalDateTime.now(BUSINESS_ZONE)
                : LocalDateTime.ofInstant(event.createdAt(), BUSINESS_ZONE));
        operationLogService.record(log);
    }

    /**
     * 按数据库列上限截断字符串，空值保持为空。
     *
     * @param value 原始文本
     * @param maxLength 最大长度
     * @return 截断后的文本
     */
    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
