package com.interviewstar.contracts.identity;

/**
 * 会员续期请求契约，由 Billing 服务在支付成功后调用 Identity 服务执行幂等续期。
 *
 * @param idempotencyKey 幂等键，通常为平台订单号
 * @param durationDays 本次续期天数，必须大于 0
 * @param source 续期来源标识，如 MOCK、WECHAT、ALIPAY
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public record MembershipRenewalRequest(
        String idempotencyKey,
        int durationDays,
        String source) {
}
