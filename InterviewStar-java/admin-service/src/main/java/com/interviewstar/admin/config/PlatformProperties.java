package com.interviewstar.admin.config;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Admin 服务配置属性，映射服务名、跨域、JWT 与会员平台配置快照。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "platform")
public class PlatformProperties {

    private String serviceName = "interviewstar-admin";
    private Duration slowRequestThreshold = Duration.ofSeconds(1);
    private Cors cors = new Cors();
    private Jwt jwt = new Jwt();
    private Membership membership = new Membership();
    private Admin admin = new Admin();

    /**
     * 跨域配置，定义允许访问的来源列表。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Getter
    @Setter
    public static class Cors {
        private List<String> allowedOrigins = new ArrayList<>(List.of("http://localhost:5173"));
    }

    /**
     * JWT 校验配置，必须与 core 服务保持相同密钥。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Getter
    @Setter
    public static class Jwt {
        private String secret = "";
        private long expiration = 86_400_000L;
    }

    /**
     * 会员平台配置快照，用于系统总览展示当前额度与模拟支付配置。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Getter
    @Setter
    public static class Membership {
        private boolean mockPaymentEnabled = true;
        private String planCode = "monthly";
        private String planName = "面试会员";
        private int priceFen = 1990;
        private int durationDays = 30;
        private int registrationGiftDays = 30;
        private int freeMonthlyInterviews = 1;
        private int memberMonthlyInterviews = 3;
    }

    /**
     * 管理总览配置，支持短期缓存减少频繁聚合查询压力。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Getter
    @Setter
    public static class Admin {
        private Duration overviewCacheTtl = Duration.ofSeconds(30);
    }
}
