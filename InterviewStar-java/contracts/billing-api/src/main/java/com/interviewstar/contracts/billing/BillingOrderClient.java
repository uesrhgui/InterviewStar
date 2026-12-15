package com.interviewstar.contracts.billing;

import com.interviewstar.contracts.common.InterviewStarFeignConfiguration;
import com.interviewstar.contracts.common.InternalServiceNames;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Billing 服务内部订单查询契约。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@FeignClient(
        name = InternalServiceNames.BILLING,
        configuration = InterviewStarFeignConfiguration.class)
public interface BillingOrderClient {

    /**
     * 按订单号查询订单状态。
     *
     * @param orderNo 订单号
     * @return 订单状态
     */
    @GetMapping("/internal/v1/billing/orders/{orderNo}")
    BillingOrderDTO getOrder(@PathVariable("orderNo") String orderNo);
}
