package com.interviewstar.identity.controller.membership;

import com.interviewstar.identity.common.response.BaseResponse;
import com.interviewstar.identity.common.response.ResultUtils;
import com.interviewstar.identity.model.entity.users.User;
import com.interviewstar.identity.model.vo.membership.MembershipStatusVO;
import com.interviewstar.identity.service.membership.MembershipStatusService;
import com.interviewstar.identity.service.users.UserService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 会员状态接口，提供当前登录用户的会员权益和月度面试额度查询。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
@RequestMapping("/api/v1/membership")
@RequiredArgsConstructor
public class MembershipController {

    private final MembershipStatusService membershipStatusService;
    private final UserService userService;

    /**
     * 查询当前登录用户的会员状态和当月面试额度。
     *
     * @param request 当前 HTTP 请求
     * @return 会员与额度状态
     */
    @GetMapping("/me")
    public BaseResponse<MembershipStatusVO> getStatus(HttpServletRequest request) {
        User user = userService.getLoginUser(request);
        return ResultUtils.success(membershipStatusService.getStatus(user));
    }
}
