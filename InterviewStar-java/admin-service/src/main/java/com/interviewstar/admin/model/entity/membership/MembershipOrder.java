package com.interviewstar.admin.model.entity.membership;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.interviewstar.admin.model.entity.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 会员订单只读投影，供系统总览聚合支付订单与收入。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("membership_order")
public class MembershipOrder extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String status;
    private Integer amountFen;
    private LocalDateTime paidAt;
}
