package com.interviewstar.platform.controller.admin;

import com.interviewstar.platform.common.response.BaseResponse;
import com.interviewstar.platform.common.response.ResultUtils;
import com.interviewstar.platform.model.vo.admin.AdminDashboardVO;
import com.interviewstar.platform.service.admin.AdminDashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理员系统总览接口，仅由安全配置允许管理员访问。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
@RequestMapping("/api/v1/admin/dashboard")
@RequiredArgsConstructor
public class AdminDashboardController {

    private final AdminDashboardService dashboardService;

    /**
     * 获取当前系统核心业务指标。
     *
     * @return 系统总览
     */
    @GetMapping("/overview")
    public BaseResponse<AdminDashboardVO> getOverview() {
        return ResultUtils.success(dashboardService.getOverview());
    }
}
