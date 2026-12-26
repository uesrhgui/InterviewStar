package com.interviewstar.billing;

import com.interviewstar.contracts.identity.IdentityAccessClient;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * InterviewStar Billing 服务启动入口，负责会员订单和支付回调。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@EnableFeignClients(clients = IdentityAccessClient.class)
@ConfigurationPropertiesScan
@SpringBootApplication
public class BillingApplication {

    /**
     * 启动 InterviewStar Billing 服务。
     *
     * @param args 进程启动参数
     */
    public static void main(String[] args) {
        SpringApplication.run(BillingApplication.class, args);
    }
}
