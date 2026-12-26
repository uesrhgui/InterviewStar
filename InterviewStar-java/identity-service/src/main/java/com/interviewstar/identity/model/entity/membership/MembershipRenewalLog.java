package com.interviewstar.identity.model.entity.membership;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 会员续期幂等日志实体，记录每次续期请求对应的幂等键及有效期变更。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@TableName("membership_renewal_log")
public class MembershipRenewalLog implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    private String idempotencyKey;

    private Long userId;

    private String source;

    private Integer durationDays;

    private LocalDateTime previousExpireAt;

    private LocalDateTime newExpireAt;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
