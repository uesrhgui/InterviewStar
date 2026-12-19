package com.interviewstar.interview.controller.reports;

import com.interviewstar.interview.common.response.BaseResponse;
import com.interviewstar.interview.common.response.ResultUtils;
import com.interviewstar.interview.model.InterviewReportVO;
import com.interviewstar.interview.model.entity.users.User;
import com.interviewstar.interview.service.reports.ReportService;
import com.interviewstar.interview.service.users.CurrentUserService;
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
    private final CurrentUserService currentUserService;

    /**
     * 查询当前用户当次面试报告。
     *
     * @param interviewId 面试 ID
     * @param request HTTP 请求
     * @return 报告视图
     */
    @GetMapping("/{interviewId}/report")
    public BaseResponse<InterviewReportVO> report(@PathVariable Long interviewId, HttpServletRequest request) {
        User user = currentUserService.getLoginUser(request);
        return ResultUtils.success(reportService.getOwnedReport(user.getId(), interviewId));
    }
}
