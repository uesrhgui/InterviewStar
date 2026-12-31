package com.interviewstar.interview.controller.reports;

import com.interviewstar.interview.common.response.BaseResponse;
import com.interviewstar.interview.common.response.ResultUtils;
import com.interviewstar.interview.model.InterviewReportVO;
import com.interviewstar.interview.model.ReportReviewProgressRequest;
import com.interviewstar.interview.model.entity.users.User;
import com.interviewstar.interview.service.reports.ReportService;
import com.interviewstar.interview.service.users.CurrentUserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 当次面试报告控制器，提供报告查询与靶向复习计划完成勾选进度持久化。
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

    /**
     * 更新当前用户当次面试评估报告的复习计划勾选完成进度。
     *
     * @param interviewId 面试 ID
     * @param progressRequest 复习进度请求体
     * @param request HTTP 请求
     * @return 已保存的主题键列表
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @PutMapping("/{interviewId}/report/review-progress")
    public BaseResponse<List<String>> updateReviewProgress(
            @PathVariable Long interviewId,
            @Valid @RequestBody ReportReviewProgressRequest progressRequest,
            HttpServletRequest request) {
        User user = currentUserService.getLoginUser(request);
        return ResultUtils.success(reportService.updateReviewProgress(
                user.getId(), interviewId, progressRequest.getCompletedTopics()));
    }
}
