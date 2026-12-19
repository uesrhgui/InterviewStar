package com.interviewstar.interview.model.entity.users;

import com.baomidou.mybatisplus.annotation.IdType;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.interviewstar.interview.common.persistence.BaseEntity;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 用户实体，保留答案宇宙字段命名并映射到当前 users 表。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("users")
public class User extends BaseEntity implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("username")
    private String userAccount;

    @JsonIgnore
    @TableField("password_hash")
    private String userPassword;

    @TableField("nickname")
    private String userName;

    @TableField("avatar_url")
    private String userAvatar;

    @TableField("profile")
    private String userProfile;

    @TableField("role")
    private String userRole;

    private String status;

    private String phoneNumber;

    private String email;

    private String grade;

    private String workExperience;

    private String expertiseDirection;

    private LocalDateTime memberExpireAt;
}
