package com.interviewstar.billing.model.vo.membership;

import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 会员订单视图，返回可用于后续二维码或模拟支付的订单快照。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class MembershipOrderVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private String orderNo;

    private String planCode;

    private String planName;

    private Integer amountFen;

    private Integer durationDays;

    private String channel;

    private String status;

    private LocalDateTime createdAt;

    private LocalDateTime paidAt;
}
