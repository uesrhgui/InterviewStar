package com.interviewstar.interview.security;

import com.interviewstar.interview.common.exception.ErrorCode;
import com.interviewstar.interview.mapper.users.UserMapper;
import com.interviewstar.interview.model.entity.users.User;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * JWT 认证过滤器，解析 Authorization 头并基于共享 users 表校验登录用户状态。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";
    private static final String BAN_ROLE = "BAN";
    private static final String ENABLED_STATUS = "ENABLED";

    private final JwtService jwtService;
    private final JwtBlacklistService jwtBlacklistService;
    private final UserMapper userMapper;
    private final SecurityErrorWriter errorWriter;

    /**
     * 解析 Bearer 令牌并校验用户状态，成功后将认证信息写入安全上下文。
     *
     * @param request 当前 HTTP 请求
     * @param response 当前 HTTP 响应
     * @param filterChain 过滤器链
     * @throws ServletException 过滤器链抛出 Servlet 异常时
     * @throws IOException 过滤器链发生 I/O 异常时
     */
    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authorization == null || !authorization.startsWith(BEARER_PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }

        try {
            String token = authorization.substring(BEARER_PREFIX.length());
            UserPrincipal tokenPrincipal = jwtService.validateToken(token);
            if (jwtBlacklistService.isRevoked(token)) {
                throw new BadCredentialsException("登录状态无效或已过期");
            }
            User user = userMapper.selectById(tokenPrincipal.userId());
            if (user == null || BAN_ROLE.equals(user.getUserRole())
                    || !ENABLED_STATUS.equals(user.getStatus())) {
                throw new BadCredentialsException("登录状态无效或已过期");
            }
            UserPrincipal principal = new UserPrincipal(user.getId(), user.getUserAccount(), user.getUserRole());
            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(principal, null, principal.authorities());
            authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(authentication);
        } catch (AuthenticationException exception) {
            SecurityContextHolder.clearContext();
            errorWriter.write(response, ErrorCode.NOT_LOGIN_ERROR, "登录状态无效或已过期");
            return;
        }

        filterChain.doFilter(request, response);
    }
}
