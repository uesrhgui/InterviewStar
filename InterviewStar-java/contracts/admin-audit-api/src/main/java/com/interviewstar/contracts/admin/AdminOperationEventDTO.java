package com.interviewstar.contracts.admin;

import java.time.Instant;

/**
 * 管理员操作审计事件。
 *
 * @param adminId 管理员 ID
 * @param adminAccount 管理员账号快照
 * @param action 操作类型
 * @param resourceType 资源类型
 * @param resourceId 资源 ID
 * @param description 中文操作摘要
 * @param requestMethod HTTP 方法
 * @param requestPath 请求路径
 * @param resultStatus 结果状态
 * @param errorMessage 失败摘要
 * @param durationMs 执行耗时
 * @param ipAddress 来源 IP
 * @param userAgent 客户端标识
 * @param traceId 追踪号
 * @param createdAt 操作时间
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public record AdminOperationEventDTO(
        Long adminId,
        String adminAccount,
        String action,
        String resourceType,
        String resourceId,
        String description,
        String requestMethod,
        String requestPath,
        String resultStatus,
        String errorMessage,
        long durationMs,
        String ipAddress,
        String userAgent,
        String traceId,
        Instant createdAt) {
}
