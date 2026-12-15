package com.interviewstar.contracts.admin;

import com.interviewstar.contracts.common.InterviewStarFeignConfiguration;
import com.interviewstar.contracts.common.InternalServiceNames;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * Admin 服务内部审计事件接入契约。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@FeignClient(
        name = InternalServiceNames.ADMIN,
        configuration = InterviewStarFeignConfiguration.class)
public interface AdminAuditClient {

    /**
     * 写入管理员操作审计事件。
     *
     * @param event 审计事件
     */
    @PostMapping("/internal/v1/admin/audit-events")
    void record(@RequestBody AdminOperationEventDTO event);
}
