package com.interviewstar.contracts.identity;

import java.time.Instant;

/**
 * 用户访问上下文，供内容与面试服务判断角色和会员权益。
 *
 * @param userId 用户 ID
 * @param role 用户角色
 * @param enabled 是否启用
 * @param member 当前是否有效会员
 * @param memberExpireAt 会员到期时间
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public record UserAccessContextDTO(
        Long userId,
        String role,
        boolean enabled,
        boolean member,
        Instant memberExpireAt) {
}
