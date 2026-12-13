package com.interviewstar.platform.model.vo.users;

import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 已登录用户视图，保留答案宇宙的脱敏字段并携带当前 JWT 登录结果。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class LoginUserVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String userName;

    private String userAvatar;

    private String userProfile;

    private String userRole;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    private String phoneNumber;

    private String email;

    private String grade;

    private String workExperience;

    private String expertiseDirection;

    private LocalDateTime memberExpireAt;

    private String token;

    private String tokenType;

    private Long expiresIn;
}
