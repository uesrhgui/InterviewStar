package com.interviewstar.platform.config;

import com.interviewstar.platform.security.JwtAuthenticationFilter;
import com.interviewstar.platform.security.RestAccessDeniedHandler;
import com.interviewstar.platform.security.RestAuthenticationEntryPoint;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * 安全配置，定义无状态 JWT 认证过滤链、对外放行接口、管理员权限与 CORS 策略。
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
     * 构建无状态安全过滤链，禁用会话与表单登录，注册 JWT 过滤器并配置访问规则。
     *
     * @param http HTTP 安全构建器
     * @return 安全过滤链
     * @throws Exception 安全过滤链构建失败时抛出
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
                                "/api/v1/system/ping",
                                "/actuator/health",
                                "/ws/interview",
                                "/api/v1/user/register",
                                "/api/v1/user/login")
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
                                "/api/v1/user/add",
                                "/api/v1/user/delete",
                                "/api/v1/user/update",
                                "/api/v1/user/get",
                                "/api/v1/user/get/vo",
                                "/api/v1/user/list/page",
                                "/api/v1/user/list/page/vo",
                                "/api/v1/questionBank/list/page",
                                "/api/v1/question/list/page",
                                "/api/v1/questionBankQuestion/list/page")
                        .hasRole("ADMIN")
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                        .requestMatchers(
                                "/api/v1/user/**",
                                "/api/v1/questionBank/**",
                                "/api/v1/question/**",
                                "/api/v1/questionBankQuestion/**",
                                "/api/v1/question-banks/**",
                                "/api/v1/questions/**",
                                "/api/v1/imports/**",
                                "/api/v1/interviews/**",
                                "/api/v1/users/**",
                                "/api/v1/membership/**")
                        .authenticated()
                        .anyRequest()
                        .denyAll());
        return http.build();
    }

    /**
     * 提供 BCrypt 密码编码器，用于密码哈希与校验。
     *
     * @return BCrypt 密码编码器
     */
    @Bean
    public static PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * 构建跨域配置源，放行配置的来源、常用请求方法与全部请求头，并暴露追踪号响应头。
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
