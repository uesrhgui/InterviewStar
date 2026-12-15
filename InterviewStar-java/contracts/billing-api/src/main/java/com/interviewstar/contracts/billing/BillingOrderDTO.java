package com.interviewstar.contracts.billing;

import java.time.Instant;

/**
 * 会员订单只读状态。
 *
 * @param orderNo 订单号
 * @param userId 用户 ID
 * @param status 订单状态
 * @param amountFen 金额，单位分
 * @param paidAt 支付时间
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public record BillingOrderDTO(
        String orderNo,
        Long userId,
        String status,
        int amountFen,
        Instant paidAt) {
}
