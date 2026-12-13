package com.interviewstar.platform.mapper.membership;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.platform.model.entity.membership.MembershipOrder;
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
}
