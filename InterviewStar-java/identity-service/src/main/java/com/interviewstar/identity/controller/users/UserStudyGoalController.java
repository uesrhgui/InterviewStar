package com.interviewstar.identity.controller.users;

import com.interviewstar.identity.common.response.BaseResponse;
import com.interviewstar.identity.common.response.ResultUtils;
import com.interviewstar.identity.model.dto.users.UserStudyGoalUpdateRequest;
import com.interviewstar.identity.model.entity.users.User;
import com.interviewstar.identity.model.vo.users.UserStudyGoalVO;
import com.interviewstar.identity.service.users.UserService;
import com.interviewstar.identity.service.users.UserStudyGoalService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户求职冲刺目标接口，提供当前登录用户目标岗位、冲刺截止日期与每日计划题量的查询和保存。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
@RequestMapping("/api/v1/user")
@RequiredArgsConstructor
public class UserStudyGoalController {

    private final UserService userService;
    private final UserStudyGoalService studyGoalService;

    /**
     * 查询当前登录用户的求职冲刺目标配置。
     *
     * @param request 当前 HTTP 请求
     * @return 求职冲刺目标视图响应
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @GetMapping("/study-goal")
    public BaseResponse<UserStudyGoalVO> getStudyGoal(HttpServletRequest request) {
        User loginUser = userService.getLoginUser(request);
        return ResultUtils.success(studyGoalService.getStudyGoal(loginUser));
    }

    /**
     * 创建或更新当前登录用户的求职冲刺目标配置。
     *
     * @param request 当前 HTTP 请求
     * @param updateRequest 目标更新请求体
     * @return 保存后的求职冲刺目标视图响应
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @PutMapping("/study-goal")
    public BaseResponse<UserStudyGoalVO> updateStudyGoal(
            HttpServletRequest request,
            @Valid @RequestBody UserStudyGoalUpdateRequest updateRequest) {
        User loginUser = userService.getLoginUser(request);
        return ResultUtils.success(studyGoalService.upsertStudyGoal(loginUser, updateRequest));
    }
}
