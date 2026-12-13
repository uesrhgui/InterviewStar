package com.interviewstar.platform.controller.admin;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.interviewstar.platform.common.response.BaseResponse;
import com.interviewstar.platform.common.response.ResultUtils;
import com.interviewstar.platform.model.dto.admin.AdminOperationLogQuery;
import com.interviewstar.platform.model.vo.admin.AdminOperationLogVO;
import com.interviewstar.platform.service.admin.AdminOperationLogService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理员操作日志查询接口，仅由安全配置允许管理员访问。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
@RequestMapping("/api/v1/admin/operation-logs")
@RequiredArgsConstructor
public class AdminOperationLogController {

    private final AdminOperationLogService operationLogService;

    /**
     * 按筛选条件分页查询管理员操作日志。
     *
     * @param query 查询请求
     * @return 操作日志分页
     */
    @PostMapping("/list")
    public BaseResponse<Page<AdminOperationLogVO>> list(@Valid @RequestBody AdminOperationLogQuery query) {
        return ResultUtils.success(operationLogService.page(query));
    }
}
