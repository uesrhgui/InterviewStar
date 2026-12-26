package com.interviewstar.contracts.identity;

/**
 * 面试月度额度预占请求契约。
 *
 * @param reservationKey 预占唯一幂等键
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public record InterviewQuotaReservationRequest(String reservationKey) {
}
