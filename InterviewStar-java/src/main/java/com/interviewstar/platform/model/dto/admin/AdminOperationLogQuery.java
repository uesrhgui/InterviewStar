package com.interviewstar.platform.model.dto.admin;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.LocalDate;
import lombok.Data;

/**
 * 管理员操作日志查询请求，支持关键词、操作者、资源、结果和日期范围筛选。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class AdminOperationLogQuery {

    @Min(value = 1, message = "页码必须大于等于 1")
    private long current = 1;

    @Min(value = 1, message = "每页条数必须大于等于 1")
    @Max(value = 100, message = "每页条数不能超过 100")
    private long pageSize = 20;

    private String keyword;

    private String adminAccount;

    private String action;

    private String resourceType;

    private String resultStatus;

    private String resourceId;

    private LocalDate startDate;

    private LocalDate endDate;
}
