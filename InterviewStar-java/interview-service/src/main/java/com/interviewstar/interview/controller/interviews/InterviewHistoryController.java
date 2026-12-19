package com.interviewstar.interview.controller.interviews;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.interviewstar.interview.common.response.BaseResponse;
import com.interviewstar.interview.common.response.ResultUtils;
import com.interviewstar.interview.model.InterviewHistoryQuery;
import com.interviewstar.interview.model.InterviewHistoryVO;
import com.interviewstar.interview.service.InterviewExportService;
import com.interviewstar.interview.service.InterviewHistoryService;
import com.interviewstar.interview.model.entity.users.User;
import com.interviewstar.interview.service.users.CurrentUserService;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 面试历史控制器，提供本人历史分页和 Markdown 导出，不提供管理员审计视图。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
@RequestMapping("/api/v1/interviews")
@RequiredArgsConstructor
public class InterviewHistoryController {

    private final InterviewHistoryService historyService;
    private final InterviewExportService exportService;
    private final CurrentUserService currentUserService;

    /**
     * 分页查询当前用户历史面试。
     *
     * @param query 筛选条件
     * @param request HTTP 请求
     * @return 历史摘要分页
     */
    @GetMapping
    public BaseResponse<Page<InterviewHistoryVO>> list(InterviewHistoryQuery query,
                                                       HttpServletRequest request) {
        User user = currentUserService.getLoginUser(request);
        return ResultUtils.success(historyService.listOwned(user.getId(), query));
    }

    /**
     * 导出当前用户当次面试为 Markdown 附件。
     *
     * @param interviewId 面试 ID
     * @param request HTTP 请求
     * @return Markdown 文件响应
     */
    @GetMapping("/{interviewId}/export")
    public ResponseEntity<String> export(@PathVariable Long interviewId, HttpServletRequest request) {
        User user = currentUserService.getLoginUser(request);
        String markdown = exportService.exportMarkdown(user.getId(), interviewId);
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename("interview-report-" + interviewId + ".md", StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(new MediaType("text", "markdown", StandardCharsets.UTF_8))
                .body(markdown);
    }
}
