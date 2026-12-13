package com.interviewstar.platform.mapper.membership;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.platform.model.entity.membership.MembershipOrder;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 会员订单 Mapper，提供订单号锁定查询和通用订单持久化能力。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface MembershipOrderMapper extends BaseMapper<MembershipOrder> {

    /**
     * 在事务内按订单号锁定未删除订单，防止重复回调重复延长会员。
     *
     * @param orderNo 平台订单号
     * @return 已锁定订单，不存在时返回 null
     */
    @Select("SELECT * FROM membership_order WHERE order_no = #{orderNo} AND deleted = 0 FOR UPDATE")
    MembershipOrder selectByOrderNoForUpdate(@Param("orderNo") String orderNo);

    /**
     * 统计全部已支付订单金额，单位分。
     *
     * @return 已支付金额
     */
    @Select("SELECT COALESCE(SUM(amount_fen), 0) FROM membership_order WHERE status = 'PAID' AND deleted = 0")
    Long sumPaidAmountFen();

    /**
     * 统计指定时间范围内已支付订单金额，单位分。
     *
     * @param startInclusive 开始时间
     * @param endExclusive 结束时间
     * @return 已支付金额
     */
    @Select("""
            SELECT COALESCE(SUM(amount_fen), 0)
            FROM membership_order
            WHERE status = 'PAID' AND deleted = 0
              AND paid_at >= #{startInclusive} AND paid_at < #{endExclusive}
            """)
    Long sumPaidAmountFenBetween(@Param("startInclusive") LocalDateTime startInclusive,
            @Param("endExclusive") LocalDateTime endExclusive);
}
