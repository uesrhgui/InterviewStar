package com.interviewstar.platform.interview.handler;

import com.interviewstar.platform.common.exception.BusinessException;
import com.interviewstar.platform.common.exception.ErrorCode;
import com.interviewstar.platform.interview.service.InterviewService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * WebSocket 一次性票据服务，使用 Redis 哈希键保存 60 秒有效的用户与面试绑定。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class WebSocketTicketService {

    private static final String KEY_PREFIX = "interview:ws-ticket:";
    private static final Duration TICKET_TTL = Duration.ofSeconds(60);
    private static final Set<String> ACTIVE_STATUSES = Set.of("INIT", "PLANNING", "INTERVIEWING");

    private final InterviewService interviewService;
    private final StringRedisTemplate stringRedisTemplate;
    private final SecureRandom secureRandom = new SecureRandom();

    /**
     * 校验当次所有权和非终态后签发票据，不在 Redis 或日志中保存票据明文。
     *
     * @param userId 用户 ID
     * @param interviewId 面试 ID
     * @return 一次性随机票据
     */
    public String issue(Long userId, Long interviewId) {
        if (!ACTIVE_STATUSES.contains(interviewService.getOwned(userId, interviewId).getStatus())) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "当前面试状态不能签发连接票据");
        }
        byte[] random = new byte[32];
        secureRandom.nextBytes(random);
        String ticket = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        try {
            stringRedisTemplate.opsForValue().set(key(ticket), userId + ":" + interviewId, TICKET_TTL);
            return ticket;
        } catch (DataAccessException exception) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "票据签发失败，请稍后重试");
        }
    }

    /**
     * 通过 Redis GETDEL 原子消费票据，重复、过期或畸形票据统一拒绝。
     *
     * @param ticket 一次性票据
     * @return 用户与面试绑定
     */
    public TicketBinding consume(String ticket) {
        if (ticket == null || ticket.isBlank()) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR, "WebSocket 票据不能为空");
        }
        String value;
        try {
            value = stringRedisTemplate.opsForValue().getAndDelete(key(ticket));
        } catch (DataAccessException exception) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR, "WebSocket 票据校验失败");
        }
        if (value == null) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR, "WebSocket 票据无效或已过期");
        }
        String[] parts = value.split(":");
        if (parts.length != 2) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR, "WebSocket 票据绑定无效");
        }
        try {
            return new TicketBinding(Long.valueOf(parts[0]), Long.valueOf(parts[1]));
        } catch (NumberFormatException exception) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR, "WebSocket 票据绑定无效");
        }
    }

    /**
     * 计算票据的 SHA-256 Redis 键。
     *
     * @param ticket 票据明文
     * @return 哈希键
     */
    private String key(String ticket) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return KEY_PREFIX + HexFormat.of().formatHex(digest.digest(ticket.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("当前 JDK 不支持 SHA-256", exception);
        }
    }

    /**
     * 一次性票据绑定的用户和面试。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    public record TicketBinding(Long userId, Long interviewId) {
    }
}
