package com.interviewstar.platform.constant;

/**
 * Redis 常量，沿用答案宇宙的签到键规则。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface RedisConstant {

    String USER_SIGN_IN_REDIS_KEY_PREFIX = "user:signins";

    /**
     * 拼接用户年度签到记录键。
     *
     * @param year 年份
     * @param userId 用户 ID
     * @return 年度签到 Bitmap 键
     */
    static String getUserSignInRedisKey(int year, long userId) {
        return String.format("%s:%s:%S", USER_SIGN_IN_REDIS_KEY_PREFIX, year, userId);
    }
}
