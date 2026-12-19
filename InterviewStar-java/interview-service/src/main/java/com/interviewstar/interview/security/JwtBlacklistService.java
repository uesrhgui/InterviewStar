package com.interviewstar.interview.security;

import com.interviewstar.interview.common.exception.BusinessException;
import com.interviewstar.interview.common.exception.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;

/**
 * JWT 注销黑名单服务，与 core 共享相同的 Redis 黑名单键格式。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class JwtBlacklistService {

    private static final String BLACKLIST_KEY_PREFIX = "user:logout:";

    private final StringRedisTemplate stringRedisTemplate;
    private final JwtService jwtService;

    /**
     * 将指定 token 加入注销黑名单，保留到 token 原过期时间。
     *
     * @param token 待注销的 JWT
     */
    public void revoke(String token) {
        long remainingSeconds = jwtService.getRemainingSeconds(token);
        if (remainingSeconds <= 0) {
            return;
        }
        try {
            stringRedisTemplate.opsForValue().set(
                    blacklistKey(token), "1", Duration.ofSeconds(remainingSeconds));
        } catch (DataAccessException exception) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "注销失败，请稍后重试");
        }
    }

    /**
     * 判断 token 是否已进入注销黑名单，Redis 不可用时按认证失败处理。
     *
     * @param token JWT 字符串
     * @return 已注销时返回 true
     */
    public boolean isRevoked(String token) {
        try {
            return Boolean.TRUE.equals(stringRedisTemplate.hasKey(blacklistKey(token)));
        } catch (DataAccessException exception) {
            throw new BadCredentialsException("登录状态无效或已过期");
        }
    }

    /**
     * 计算 token 对应的 Redis 黑名单键。
     *
     * @param token JWT 字符串
     * @return 包含 SHA-256 哈希的黑名单键
     */
    private String blacklistKey(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(token.getBytes(StandardCharsets.UTF_8));
            return BLACKLIST_KEY_PREFIX + HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("当前 JDK 不支持 SHA-256", exception);
        }
    }
}
