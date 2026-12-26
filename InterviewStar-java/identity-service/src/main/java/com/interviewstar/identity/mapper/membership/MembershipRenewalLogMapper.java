package com.interviewstar.identity.mapper.membership;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.identity.model.entity.membership.MembershipRenewalLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 会员续期幂等日志 Mapper。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface MembershipRenewalLogMapper extends BaseMapper<MembershipRenewalLog> {

    /**
     * 按幂等键查询续期记录。
     *
     * @param idempotencyKey 续期幂等键
     * @return 续期记录，不存在时返回 null
     */
    @Select("""
            SELECT * FROM membership_renewal_log
            WHERE idempotency_key = #{idempotencyKey}
            """)
    MembershipRenewalLog selectByIdempotencyKey(@Param("idempotencyKey") String idempotencyKey);

    /**
     * 在事务内按幂等键锁定续期记录。
     *
     * @param idempotencyKey 续期幂等键
     * @return 已锁定续期记录，不存在时返回 null
     */
    @Select("""
            SELECT * FROM membership_renewal_log
            WHERE idempotency_key = #{idempotencyKey}
            FOR UPDATE
            """)
    MembershipRenewalLog selectByIdempotencyKeyForUpdate(@Param("idempotencyKey") String idempotencyKey);
}
