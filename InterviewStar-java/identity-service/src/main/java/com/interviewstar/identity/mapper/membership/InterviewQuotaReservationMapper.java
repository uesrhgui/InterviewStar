package com.interviewstar.identity.mapper.membership;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.identity.model.entity.membership.InterviewQuotaReservation;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 面试月度额度预占记录 Mapper。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface InterviewQuotaReservationMapper extends BaseMapper<InterviewQuotaReservation> {

    /**
     * 按预占幂等键查询额度预占记录。
     *
     * @param reservationKey 预占唯一幂等键
     * @return 预占记录，不存在时返回 null
     */
    @Select("""
            SELECT * FROM interview_quota_reservation
            WHERE reservation_key = #{reservationKey}
            """)
    InterviewQuotaReservation selectByReservationKey(@Param("reservationKey") String reservationKey);

    /**
     * 在事务内按预占幂等键锁定额度预占记录。
     *
     * @param reservationKey 预占唯一幂等键
     * @return 已锁定预占记录，不存在时返回 null
     */
    @Select("""
            SELECT * FROM interview_quota_reservation
            WHERE reservation_key = #{reservationKey}
            FOR UPDATE
            """)
    InterviewQuotaReservation selectByReservationKeyForUpdate(@Param("reservationKey") String reservationKey);
}
