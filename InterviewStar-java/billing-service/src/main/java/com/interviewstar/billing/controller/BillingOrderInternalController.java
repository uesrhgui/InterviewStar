package com.interviewstar.billing.controller;

import com.interviewstar.billing.service.membership.MembershipService;
import com.interviewstar.contracts.billing.BillingOrderDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Billing 内部订单查询接口，按既有 BillingOrderClient 契约返回裸订单状态 DTO。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
@RequestMapping("/internal/v1/billing")
@RequiredArgsConstructor
public class BillingOrderInternalController {

    private final MembershipService membershipService;

    /**
     * 按订单号查询会员订单状态。
     *
     * @param orderNo 平台订单号
     * @return 订单只读状态
     */
    @GetMapping("/orders/{orderNo}")
    public BillingOrderDTO getOrder(@PathVariable String orderNo) {
        return membershipService.getOrder(orderNo);
    }
}
