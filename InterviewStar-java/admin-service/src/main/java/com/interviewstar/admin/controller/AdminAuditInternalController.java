package com.interviewstar.admin.controller;

import com.interviewstar.admin.service.admin.AdminAuditService;
import com.interviewstar.contracts.admin.AdminOperationEventDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin 内部审计事件接口，供其他服务通过 OpenFeign 写入管理员操作日志。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
@RequestMapping("/internal/v1/admin")
@RequiredArgsConstructor
public class AdminAuditInternalController {

    private final AdminAuditService auditService;

    /**
     * 接收管理员操作审计事件并持久化到 admin_operation_log。
     *
     * @param event 审计事件契约
     */
    @PostMapping("/audit-events")
    public void record(@RequestBody AdminOperationEventDTO event) {
        auditService.record(event);
    }
}
