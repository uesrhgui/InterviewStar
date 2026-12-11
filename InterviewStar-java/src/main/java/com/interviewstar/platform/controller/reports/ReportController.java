package com.interviewstar.platform.controller.reports;

import com.interviewstar.platform.common.response.BaseResponse;
import com.interviewstar.platform.common.response.ResultUtils;
import com.interviewstar.platform.interview.model.InterviewReportVO;
import com.interviewstar.platform.model.entity.users.User;
import com.interviewstar.platform.service.reports.ReportService;
import com.interviewstar.platform.service.users.UserService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 当次面试报告控制器，不提供历史报告列表、导出或管理接口。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
@RequestMapping("/api/v1/interviews")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;
    private final UserService userService;

    /**
     * 查询当前用户当次面试报告。
     *
     * @param interviewId 面试 ID
     * @param request HTTP 请求
     * @return 报告视图
     */
    @GetMapping("/{interviewId}/report")
    public BaseResponse<InterviewReportVO> report(@PathVariable Long interviewId, HttpServletRequest request) {
        User user = userService.getLoginUser(request);
        return ResultUtils.success(reportService.getOwnedReport(user.getId(), interviewId));
    }
}
