package com.interviewstar.billing.controller.membership;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.interviewstar.billing.common.response.BaseResponse;
import com.interviewstar.billing.common.response.ResultUtils;
import com.interviewstar.billing.model.dto.membership.MembershipOrderCreateRequest;
import com.interviewstar.billing.model.entity.users.User;
import com.interviewstar.billing.model.vo.membership.MembershipOrderVO;
import com.interviewstar.billing.model.vo.membership.MembershipStatusVO;
import com.interviewstar.billing.service.membership.MembershipService;
import com.interviewstar.billing.service.users.CurrentUserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 会员订单接口，提供本人订单分页查询、订单创建和本地模拟支付回调；会员状态查询由 Identity Service 承载。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
@RequestMapping("/api/v1/membership")
@RequiredArgsConstructor
public class MembershipController {

    private final MembershipService membershipService;
    private final CurrentUserService currentUserService;

    /**
     * 分页查询当前登录用户本人的会员订单历史记录。
     *
     * @param request 当前 HTTP 请求
     * @param page 页码，默认 1
     * @param size 每页条数，默认 10，最大 50
     * @param status 可选订单状态筛选
     * @return 会员订单视图分页
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @GetMapping("/orders")
    public BaseResponse<Page<MembershipOrderVO>> listOrders(
            HttpServletRequest request,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String status) {
        User user = currentUserService.getLoginUser(request);
        return ResultUtils.success(membershipService.listOrders(user, page, size, status));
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
        User user = currentUserService.getLoginUser(request);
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
        User user = currentUserService.getLoginUser(request);
        return ResultUtils.success(membershipService.mockPay(user, orderNo));
    }
}
