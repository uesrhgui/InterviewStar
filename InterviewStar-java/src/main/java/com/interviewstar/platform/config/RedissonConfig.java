package com.interviewstar.platform.config;

import lombok.Data;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Redisson 配置，复制旧单机客户端并复用当前 spring.data.redis 连接属性。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "spring.data.redis")
public class RedissonConfig {

    private String host = "localhost";

    private Integer port = 6379;

    private Integer database = 0;

    private String password;

    /**
     * 创建与 Spring Data Redis 使用相同主机、端口、数据库和密码的 Redisson 客户端。
     *
     * @return Redisson 客户端
     */
    @Bean(destroyMethod = "shutdown")
    public RedissonClient redissonClient() {
        Config config = new Config();
        config.useSingleServer()
                .setAddress("redis://" + host + ":" + port)
                .setDatabase(database)
                .setPassword(password == null || password.isBlank() ? null : password);
        return Redisson.create(config);
    }
}
