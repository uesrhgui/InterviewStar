package com.interviewstar.platform.model.vo.membership;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 会员与面试额度状态视图，同时携带当前服务端套餐快照供前端展示。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class MembershipStatusVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Boolean memberActive;

    private LocalDateTime memberExpireAt;

    private LocalDate usageMonth;

    private Integer monthlyInterviewUsed;

    private Integer monthlyInterviewLimit;

    private Integer monthlyInterviewRemaining;

    private Integer memberMonthlyInterviews;

    private Boolean unlimited;

    private String planCode;

    private String planName;

    private Integer priceFen;

    private Integer durationDays;

    private Boolean mockPaymentEnabled;
}
