package com.interviewstar.interview.security;

import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * 已认证用户主体，承载用户标识、用户名与角色。
 *
 * @param userId 用户主键
 * @param username 用户名
 * @param role 角色名称
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public record UserPrincipal(Long userId, String username, String role) {

    /**
     * 将角色转换为 Spring Security 授权集合。
     *
     * @return 形如 ROLE_xxx 的授权集合
     */
    public List<GrantedAuthority> authorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role));
    }
}
