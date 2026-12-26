package com.interviewstar.identity.config;

import com.interviewstar.identity.security.JwtAuthenticationFilter;
import com.interviewstar.identity.security.RestAccessDeniedHandler;
import com.interviewstar.identity.security.RestAuthenticationEntryPoint;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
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
 * Identity 服务安全配置，复用平台 JWT 无状态认证、管理员授权与 CORS 规则。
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
     * 构建无状态安全过滤链，放行注册登录和内部访问上下文，管理员用户管理要求 ADMIN 角色。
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
                                "/api/v1/user/register",
                                "/api/v1/user/login",
                                "/internal/v1/identity/users/*/access-context",
                                "/internal/v1/identity/users/*/membership/renewals",
                                "/internal/v1/identity/users/*/interview-quota/reservations",
                                "/internal/v1/identity/interview-quota/reservations/*/confirm",
                                "/internal/v1/identity/interview-quota/reservations/*/release")
                        .permitAll()
                        .requestMatchers(
                                "/api/v1/user/add",
                                "/api/v1/user/delete",
                                "/api/v1/user/update",
                                "/api/v1/user/get",
                                "/api/v1/user/get/vo",
                                "/api/v1/user/list/page",
                                "/api/v1/user/list/page/vo")
                        .hasRole("ADMIN")
                        .requestMatchers(
                                "/api/v1/user/**",
                                "/api/v1/membership/me")
                        .authenticated()
                        .anyRequest().denyAll());
        return http.build();
    }

    /**
     * 提供 BCrypt 密码编码器，用于用户密码哈希与校验。
     *
     * @return BCrypt 密码编码器
     */
    @Bean
    public static PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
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
