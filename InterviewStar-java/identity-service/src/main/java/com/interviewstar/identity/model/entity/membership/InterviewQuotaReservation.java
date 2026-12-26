package com.interviewstar.identity.model.entity.membership;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 面试月度额度预占记录实体，支持跨服务预占、确认、释放与幂等重试。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@TableName("interview_quota_reservation")
public class InterviewQuotaReservation implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    private String reservationKey;

    private Long userId;

    private LocalDate usageMonth;

    private String status;

    private Boolean counted;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
