package com.interviewstar.content.config;

import com.interviewstar.content.security.JwtAuthenticationFilter;
import com.interviewstar.content.security.RestAccessDeniedHandler;
import com.interviewstar.content.security.RestAuthenticationEntryPoint;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Content 服务安全配置，复用平台 JWT 无状态认证、管理员授权与 CORS 规则。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Configuration
@RequiredArgsConstructor
public class SecurityConfig {

    private final RestAuthenticationEntryPoint authenticationEntryPoint;
    private final RestAccessDeniedHandler accessDeniedHandler;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    /**
     * 构建无状态安全过滤链，保持与 core 一致的公开读、登录写和管理员权限规则。
     *
     * @param http HTTP 安全构建器
     * @return 安全过滤链
     * @throws Exception 过滤链构建失败时抛出
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(
                                "/health",
                                "/actuator/health",
                                "/internal/v1/content/questions/batch")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/api/v1/question-banks",
                                "/api/v1/question-banks/*/questions",
                                "/api/v1/questionBank/get/vo",
                                "/api/v1/question/get/vo",
                                "/api/v1/questionBankQuestion/get/vo")
                        .permitAll()
                        .requestMatchers(HttpMethod.POST,
                                "/api/v1/questionBank/list/page/vo",
                                "/api/v1/question/list/page/vo",
                                "/api/v1/question/list/page/vo/sentinel",
                                "/api/v1/question/search/page/vo",
                                "/api/v1/questionBankQuestion/list/page/vo")
                        .permitAll()
                        .requestMatchers(
                                "/api/v1/questionBank/list/page",
                                "/api/v1/question/list/page",
                                "/api/v1/questionBankQuestion/list/page",
                                "/api/v1/admin/question-banks/**")
                        .hasRole("ADMIN")
                        .requestMatchers(
                                "/api/v1/questionBank/**",
                                "/api/v1/question/**",
                                "/api/v1/questionBankQuestion/**",
                                "/api/v1/question-banks/**",
                                "/api/v1/questions/**",
                                "/api/v1/imports/**",
                                "/api/v1/practice/**")
                        .authenticated()
                        .anyRequest().denyAll());
        return http.build();
    }

    /**
     * 构建跨域配置源，放行配置来源、常用方法和全部请求头并暴露追踪号。
     *
     * @param properties 平台配置
     * @return 基于 URL 匹配的跨域配置源
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource(PlatformProperties properties) {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(properties.getCors().getAllowedOrigins());
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setExposedHeaders(List.of("X-Trace-Id"));
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
