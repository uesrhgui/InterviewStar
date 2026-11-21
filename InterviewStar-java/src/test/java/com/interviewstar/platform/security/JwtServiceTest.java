package com.interviewstar.platform.security;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.interviewstar.platform.config.PlatformProperties;
import org.junit.jupiter.api.Test;

/**
 * 验证 JwtService 对不安全密钥配置的拒绝行为。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class JwtServiceTest {

    /**
     * 验证使用硬编码的开发默认密钥构造服务时会抛出异常并提示配置 JWT_SECRET。
     */
    @Test
    void rejectsHardcodedDevelopmentSecret() {
        PlatformProperties properties = new PlatformProperties();
        properties.getJwt().setSecret("interviewstar-dev-secret-change-me");

        assertThatThrownBy(() -> new JwtService(properties))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
    }
}
