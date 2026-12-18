package com.interviewstar.admin.service.admin;

import com.interviewstar.contracts.admin.AdminOperationEventDTO;

/**
 * 管理员审计事件接入服务，负责将内部事件契约转换为持久化日志。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface AdminAuditService {

    /**
     * 校验并写入一条管理员操作审计事件。
     *
     * @param event 审计事件契约
     */
    void record(AdminOperationEventDTO event);
}
