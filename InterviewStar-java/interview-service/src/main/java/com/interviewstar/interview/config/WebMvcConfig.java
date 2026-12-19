package com.interviewstar.interview.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.config.annotation.ContentNegotiationConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web MVC 配置，统一接口内容协商策略，默认以 JSON 响应。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    /**
     * 配置内容协商：忽略 Accept 头与参数扩展，默认使用 JSON 媒体类型。
     *
     * @param configurer 内容协商配置器
     */
    @Override
    public void configureContentNegotiation(ContentNegotiationConfigurer configurer) {
        configurer
                .favorParameter(false)
                .ignoreAcceptHeader(true)
                .defaultContentType(MediaType.APPLICATION_JSON)
                .mediaType("json", MediaType.APPLICATION_JSON);
    }
}
