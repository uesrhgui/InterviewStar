package com.interviewstar.rag.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 用户只读投影，仅读取会员权限复核所需的角色、到期时间和逻辑删除状态。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@TableName("users")
public class RagUser {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("role")
    private String userRole;

    private LocalDateTime memberExpireAt;

    @TableLogic
    private Integer deleted;
}
