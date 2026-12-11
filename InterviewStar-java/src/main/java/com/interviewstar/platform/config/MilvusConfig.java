package com.interviewstar.platform.config;

import io.milvus.v2.client.ConnectConfig;
import io.milvus.v2.client.MilvusClientV2;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Milvus 客户端配置，复制 InterviewAgent 连接方式并复用平台现有 Milvus 属性。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Configuration
public class MilvusConfig {

    /**
     * 创建 Milvus 客户端，不在 Bean 创建阶段访问外部服务。
     *
     * @param properties 平台配置
     * @return Milvus 客户端
     */
    @Bean
    public MilvusClientV2 milvusClient(PlatformProperties properties) {
        String uri = String.format("http://%s:%d",
                properties.getMilvus().getHost(), properties.getMilvus().getPort());
        return new MilvusClientV2(ConnectConfig.builder().uri(uri).build());
    }
}
