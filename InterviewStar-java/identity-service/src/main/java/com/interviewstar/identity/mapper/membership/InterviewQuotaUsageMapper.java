package com.interviewstar.identity.mapper.membership;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.identity.model.entity.membership.InterviewQuotaUsage;
import java.time.LocalDate;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 面试月度额度 Mapper，提供用户月份维度查询与锁定查询。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface InterviewQuotaUsageMapper extends BaseMapper<InterviewQuotaUsage> {

    /**
     * 查询指定用户自然月的额度记录。
     *
     * @param userId 用户 ID
     * @param usageMonth 自然月首日
     * @return 额度记录，不存在时返回 null
     */
    @Select("""
            SELECT * FROM interview_quota_usage
            WHERE user_id = #{userId} AND usage_month = #{usageMonth}
            """)
    InterviewQuotaUsage selectByUserAndMonth(
            @Param("userId") Long userId,
            @Param("usageMonth") LocalDate usageMonth);

    /**
     * 在事务内锁定指定用户月份的额度记录。
     *
     * @param userId 用户 ID
     * @param usageMonth 自然月首日
     * @return 已锁定额度记录，不存在时返回 null
     */
    @Select("""
            SELECT * FROM interview_quota_usage
            WHERE user_id = #{userId} AND usage_month = #{usageMonth}
            FOR UPDATE
            """)
    InterviewQuotaUsage selectByUserAndMonthForUpdate(
            @Param("userId") Long userId,
            @Param("usageMonth") LocalDate usageMonth);
}
