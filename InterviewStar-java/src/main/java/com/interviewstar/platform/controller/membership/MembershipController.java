package com.interviewstar.platform.controller.membership;

import com.interviewstar.platform.common.response.BaseResponse;
import com.interviewstar.platform.common.response.ResultUtils;
import com.interviewstar.platform.model.dto.membership.MembershipOrderCreateRequest;
import com.interviewstar.platform.model.entity.users.User;
import com.interviewstar.platform.model.vo.membership.MembershipOrderVO;
import com.interviewstar.platform.model.vo.membership.MembershipStatusVO;
import com.interviewstar.platform.service.membership.MembershipService;
import com.interviewstar.platform.service.users.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 会员接口，提供会员状态查询、订单创建和本地模拟支付回调。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
@RequestMapping("/api/v1/membership")
@RequiredArgsConstructor
public class MembershipController {

    private final MembershipService membershipService;
    private final UserService userService;

    /**
     * 查询当前用户的会员状态和本月面试额度。
     *
     * @param request 当前 HTTP 请求
     * @return 会员与额度状态
     */
    @GetMapping("/me")
    public BaseResponse<MembershipStatusVO> getStatus(HttpServletRequest request) {
        User user = userService.getLoginUser(request);
        return ResultUtils.success(membershipService.getStatus(user));
    }

    /**
     * 按服务端配置的会员套餐创建待支付订单。
     *
     * @param request 当前 HTTP 请求
     * @param createRequest 订单创建请求
     * @return 会员订单视图
     */
    @PostMapping("/orders")
    public BaseResponse<MembershipOrderVO> createOrder(
            HttpServletRequest request,
            @Valid @RequestBody MembershipOrderCreateRequest createRequest) {
        User user = userService.getLoginUser(request);
        return ResultUtils.success(membershipService.createOrder(user, createRequest.getPlanCode()));
    }

    /**
     * 模拟支付平台回调，成功后更新会员有效期。
     *
     * @param request 当前 HTTP 请求
     * @param orderNo 平台订单号
     * @return 更新后的会员与额度状态
     */
    @PostMapping("/orders/{orderNo}/mock-pay")
    public BaseResponse<MembershipStatusVO> mockPay(
            HttpServletRequest request,
            @PathVariable String orderNo) {
        User user = userService.getLoginUser(request);
        return ResultUtils.success(membershipService.mockPay(user, orderNo));
    }
}
