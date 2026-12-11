package com.interviewstar.platform.config;

import com.interviewstar.platform.interview.handler.InterviewWebSocketHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

/**
 * 面试 WebSocket 配置，注册一次性票据入口并复用平台允许来源，不再通过 WebSocket 上传题库。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Configuration
@EnableWebSocket
@RequiredArgsConstructor
public class WebSocketConfig implements WebSocketConfigurer {

    private final InterviewWebSocketHandler interviewWebSocketHandler;
    private final PlatformProperties properties;

    /**
     * 注册 /ws/interview 处理器，握手后的真实身份仅由一次性票据决定。
     *
     * @param registry WebSocket 注册器
     */
    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(interviewWebSocketHandler, "/ws/interview")
                .setAllowedOrigins(properties.getCors().getAllowedOrigins().toArray(String[]::new));
    }

    /**
     * 设置面试文本与二进制消息上限及 10 分钟空闲超时。
     *
     * @return WebSocket 容器配置
     */
    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
            prefix = "platform.interview", name = "websocket-container-enabled",
            havingValue = "true", matchIfMissing = true)
    public ServletServerContainerFactoryBean createWebSocketContainer() {
        ServletServerContainerFactoryBean container = new ServletServerContainerFactoryBean();
        container.setMaxTextMessageBufferSize(1024 * 1024);
        container.setMaxBinaryMessageBufferSize(1024 * 1024);
        container.setMaxSessionIdleTimeout(600_000L);
        return container;
    }
}
