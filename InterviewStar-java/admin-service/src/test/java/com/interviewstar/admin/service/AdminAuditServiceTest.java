package com.interviewstar.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.interviewstar.admin.common.exception.BusinessException;
import com.interviewstar.admin.common.trace.TraceContext;
import com.interviewstar.admin.model.entity.admin.AdminOperationLog;
import com.interviewstar.admin.service.admin.AdminOperationLogService;
import com.interviewstar.admin.service.admin.impl.AdminAuditServiceImpl;
import com.interviewstar.contracts.admin.AdminOperationEventDTO;
import java.time.Instant;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Admin 审计事件接入服务单元测试，验证时区转换、字段截断和非法事件拒绝。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class AdminAuditServiceTest {

    /**
     * 验证事件时间转换为东八区、超长字段截断且缺省 traceId 使用当前请求上下文。
     */
    @Test
    void mapsEventWithBusinessZoneTruncationAndTraceFallback() {
        AdminOperationLogService operationLogService = mock(AdminOperationLogService.class);
        AdminAuditServiceImpl service = new AdminAuditServiceImpl(operationLogService);
        String description = "描".repeat(600);
        AdminOperationEventDTO event = new AdminOperationEventDTO(
                7L,
                "a".repeat(80),
                "CREATE",
                "QUESTION_BANK",
                "r".repeat(80),
                description,
                "POST",
                "/" + "p".repeat(600),
                "SUCCESS",
                null,
                -5L,
                "127.0.0.1",
                "u".repeat(600),
                null,
                Instant.parse("2026-12-18T13:00:00Z"));
        TraceContext.set("trace-fallback-1234");
        try {
            service.record(event);
        } finally {
            TraceContext.clear();
        }

        ArgumentCaptor<AdminOperationLog> captor = ArgumentCaptor.forClass(AdminOperationLog.class);
        verify(operationLogService).record(captor.capture());
        AdminOperationLog log = captor.getValue();
        assertThat(log.getAdminId()).isEqualTo(7L);
        assertThat(log.getAdminAccount()).hasSize(64);
        assertThat(log.getDescription()).hasSize(512);
        assertThat(log.getRequestPath()).hasSize(512);
        assertThat(log.getUserAgent()).hasSize(512);
        assertThat(log.getDurationMs()).isZero();
        assertThat(log.getTraceId()).isEqualTo("trace-fallback-1234");
        assertThat(log.getCreatedAt()).isEqualTo(LocalDateTime.of(2026, 12, 18, 21, 0));
    }

    /**
     * 验证缺少必填字段或结果状态非法时不写入日志。
     */
    @Test
    void rejectsInvalidEventBeforePersistence() {
        AdminOperationLogService operationLogService = mock(AdminOperationLogService.class);
        AdminAuditServiceImpl service = new AdminAuditServiceImpl(operationLogService);
        AdminOperationEventDTO missingDescription = new AdminOperationEventDTO(
                7L, "admin", "CREATE", "QUESTION_BANK", "1", " ", "POST",
                "/api/v1/questionBank/add", "SUCCESS", null, 1L,
                "127.0.0.1", "agent", "trace-12345678", Instant.now());
        AdminOperationEventDTO invalidStatus = new AdminOperationEventDTO(
                7L, "admin", "CREATE", "QUESTION_BANK", "1", "新增", "POST",
                "/api/v1/questionBank/add", "UNKNOWN", null, 1L,
                "127.0.0.1", "agent", "trace-12345678", Instant.now());

        assertThatThrownBy(() -> service.record(missingDescription))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("审计事件缺少必填字段");
        assertThatThrownBy(() -> service.record(invalidStatus))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("审计结果状态无效");
        verify(operationLogService, never()).record(any());
    }
}
