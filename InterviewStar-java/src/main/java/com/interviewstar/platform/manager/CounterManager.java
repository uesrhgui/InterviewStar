package com.interviewstar.platform.manager;

import java.time.Instant;
import java.util.Collections;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RScript;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.IntegerCodec;
import org.springframework.stereotype.Service;

/**
 * 通用计数器，保留答案宇宙基于 Redis Lua 的时间窗口计数与过期策略。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class CounterManager {

    private final RedissonClient redissonClient;

    /**
     * 增加并返回默认一分钟窗口内的计数。
     *
     * @param key 计数键
     * @return 当前计数，空键返回 0
     */
    public long incrAndGetCounter(String key) {
        return incrAndGetCounter(key, 1, TimeUnit.MINUTES);
    }

    /**
     * 增加并返回指定时间窗口内的计数，窗口与过期时间一致。
     *
     * @param key 计数键
     * @param timeInterval 时间间隔
     * @param timeUnit 时间单位
     * @return 当前计数
     */
    public long incrAndGetCounter(String key, int timeInterval, TimeUnit timeUnit) {
        int expirationSeconds = switch (timeUnit) {
            case SECONDS -> timeInterval;
            case MINUTES -> timeInterval * 60;
            case HOURS -> timeInterval * 60 * 60;
            default -> throw new IllegalArgumentException("Unsupported TimeUnit. Use SECONDS, MINUTES, or HOURS.");
        };
        return incrAndGetCounter(key, timeInterval, timeUnit, expirationSeconds);
    }

    /**
     * 使用旧 Lua 原子逻辑增加时间片计数，并在首次写入时设置独立过期时间。
     *
     * @param key 计数键
     * @param timeInterval 时间间隔
     * @param timeUnit 时间单位
     * @param expirationTimeInSeconds 过期秒数
     * @return 当前计数，空键返回 0
     */
    public long incrAndGetCounter(String key, int timeInterval, TimeUnit timeUnit, long expirationTimeInSeconds) {
        if (key == null || key.isBlank()) {
            return 0;
        }
        long timeFactor = switch (timeUnit) {
            case SECONDS -> Instant.now().getEpochSecond() / timeInterval;
            case MINUTES -> Instant.now().getEpochSecond() / timeInterval / 60;
            case HOURS -> Instant.now().getEpochSecond() / timeInterval / 3600;
            default -> throw new IllegalArgumentException("不支持的单位");
        };
        String redisKey = key + ":" + timeFactor;
        String luaScript = "if redis.call('exists', KEYS[1]) == 1 then "
                + " return redis.call('incr', KEYS[1]); "
                + "else "
                + " redis.call('set', KEYS[1], 1); "
                + " redis.call('expire', KEYS[1], ARGV[1]); "
                + " return 1; "
                + "end";
        RScript script = redissonClient.getScript(IntegerCodec.INSTANCE);
        Object count = script.eval(RScript.Mode.READ_WRITE, luaScript, RScript.ReturnType.INTEGER,
                Collections.singletonList(redisKey), expirationTimeInSeconds);
        return ((Number) count).longValue();
    }
}
