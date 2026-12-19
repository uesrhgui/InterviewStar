package com.interviewstar.interview.handler;

import com.interviewstar.interview.common.response.BaseResponse;
import com.interviewstar.interview.common.response.ResultUtils;
import com.interviewstar.interview.model.InterviewCreateRequest;
import com.interviewstar.interview.model.InterviewQuestionVO;
import com.interviewstar.interview.model.InterviewSessionVO;
import com.interviewstar.interview.service.InterviewService;
import com.interviewstar.interview.model.entity.users.User;
import com.interviewstar.interview.service.users.CurrentUserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 当次 AI 面试控制器，提供创建、所有权查询、题目快照和一次性 WebSocket 票据入口。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
@RequestMapping("/api/v1/interviews")
@RequiredArgsConstructor
public class InterviewController {

    private final InterviewService interviewService;
    private final WebSocketTicketService ticketService;
    private final CurrentUserService currentUserService;

    /**
     * 创建当前用户的当次面试。
     *
     * @param httpRequest HTTP 请求
     * @param request 创建参数
     * @return 面试 ID
     */
    @PostMapping
    public BaseResponse<Long> create(HttpServletRequest httpRequest,
                                     @Valid @RequestBody InterviewCreateRequest request) {
        User user = currentUserService.getLoginUser(httpRequest);
        return ResultUtils.success(interviewService.create(user.getId(), request));
    }

    /**
     * 查询当前用户的当次会话，不包含 JD、简历等敏感原文。
     *
     * @param interviewId 面试 ID
     * @param httpRequest HTTP 请求
     * @return 会话视图
     */
    @GetMapping("/{interviewId}")
    public BaseResponse<InterviewSessionVO> get(@PathVariable Long interviewId, HttpServletRequest httpRequest) {
        User user = currentUserService.getLoginUser(httpRequest);
        return ResultUtils.success(interviewService.getOwned(user.getId(), interviewId));
    }

    /**
     * 查询当前用户当次面试的题目快照和问答状态。
     *
     * @param interviewId 面试 ID
     * @param httpRequest HTTP 请求
     * @return 题目视图列表
     */
    @GetMapping("/{interviewId}/questions")
    public BaseResponse<List<InterviewQuestionVO>> questions(@PathVariable Long interviewId,
                                                             HttpServletRequest httpRequest) {
        User user = currentUserService.getLoginUser(httpRequest);
        return ResultUtils.success(interviewService.listOwnedQuestions(user.getId(), interviewId));
    }

    /**
     * 当前用户主动删除面试及其回答数据。
     *
     * @param interviewId 面试 ID
     * @param httpRequest HTTP 请求
     * @return 空成功响应
     */
    @DeleteMapping("/{interviewId}")
    public BaseResponse<Boolean> delete(@PathVariable Long interviewId, HttpServletRequest httpRequest) {
        User user = currentUserService.getLoginUser(httpRequest);
        interviewService.deleteOwned(user.getId(), interviewId);
        return ResultUtils.success(true);
    }

    /**
     * 为当前用户的活动面试签发 60 秒一次性 WebSocket 票据。
     *
     * @param interviewId 面试 ID
     * @param httpRequest HTTP 请求
     * @return 一次性票据
     */
    @PostMapping("/{interviewId}/ws-ticket")
    public BaseResponse<String> issueTicket(@PathVariable Long interviewId, HttpServletRequest httpRequest) {
        User user = currentUserService.getLoginUser(httpRequest);
        return ResultUtils.success(ticketService.issue(user.getId(), interviewId));
    }
}
