package com.interviewstar.platform.model.entity.membership;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.interviewstar.platform.common.persistence.BaseEntity;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 会员购买订单实体，保存套餐与金额快照并为真实支付渠道预留交易字段。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("membership_order")
public class MembershipOrder extends BaseEntity implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    private String orderNo;

    private Long userId;

    private String planCode;

    private String planName;

    private Integer amountFen;

    private Integer durationDays;

    private String channel;

    private String status;

    private String providerTradeNo;

    private LocalDateTime paidAt;
}
