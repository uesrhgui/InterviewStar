package com.interviewstar.interview.security;

import com.interviewstar.interview.config.PlatformProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;

/**
 * JWT 令牌签发与校验服务，复用平台 JWT_SECRET 以信任 core 签发的用户令牌。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
public class JwtService {

    private static final String INVALID_TOKEN_MESSAGE = "登录状态无效或已过期";

    private final SecretKey key;
    private final long expirationMillis;

    /**
     * 校验并初始化签名密钥与令牌有效期。
     *
     * @param properties 平台配置，提供 JWT 密钥与有效期
     * @throws IllegalStateException 密钥缺失、过短或有效期非法时
     */
    public JwtService(PlatformProperties properties) {
        String configuredSecret = properties.getJwt().getSecret();
        if (configuredSecret == null
                || configuredSecret.isBlank()
                || "interviewstar-dev-secret-change-me".equals(configuredSecret)) {
            throw new IllegalStateException("必须通过 JWT_SECRET 配置独立的签名密钥");
        }
        byte[] secret = configuredSecret.getBytes(StandardCharsets.UTF_8);
        if (secret.length < 32) {
            throw new IllegalStateException("JWT_SECRET 必须至少包含 32 字节");
        }
        this.expirationMillis = properties.getJwt().getExpiration();
        if (expirationMillis <= 0) {
            throw new IllegalStateException("JWT expiration 必须大于 0");
        }
        this.key = Keys.hmacShaKeyFor(secret);
    }

    /**
     * 为指定用户主体签发 JWT。
     *
     * @param principal 用户主体
     * @return 序列化后的 JWT 字符串
     */
    public String generateToken(UserPrincipal principal) {
        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plusMillis(expirationMillis);
        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(principal.userId().toString())
                .claim("username", principal.username())
                .claim("role", principal.role())
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(expiresAt))
                .signWith(key)
                .compact();
    }

    /**
     * 校验 JWT 签名与内容并还原用户主体。
     *
     * @param token JWT 字符串
     * @return 解析出的用户主体
     * @throws BadCredentialsException 令牌无效、过期或缺少必要声明时
     */
    public UserPrincipal validateToken(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            Long userId = Long.valueOf(claims.getSubject());
            String username = claims.get("username", String.class);
            String role = claims.get("role", String.class);
            if (username == null || username.isBlank() || role == null || role.isBlank()) {
                throw new BadCredentialsException(INVALID_TOKEN_MESSAGE);
            }
            return new UserPrincipal(userId, username, role);
        } catch (JwtException | IllegalArgumentException exception) {
            throw new BadCredentialsException(INVALID_TOKEN_MESSAGE);
        }
    }

    /**
     * 获取令牌有效期折算后的秒数。
     *
     * @return 有效期秒数
     */
    public long getExpirationSeconds() {
        return expirationMillis / 1000;
    }

    /**
     * 计算 token 距离过期还有多少秒。
     *
     * @param token JWT 字符串
     * @return 剩余有效秒数，已过期时为 0
     */
    public long getRemainingSeconds(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            long remainingMillis = claims.getExpiration().getTime() - Instant.now().toEpochMilli();
            return Math.max(0, (remainingMillis + 999) / 1000);
        } catch (JwtException | IllegalArgumentException exception) {
            throw new BadCredentialsException(INVALID_TOKEN_MESSAGE);
        }
    }
}
