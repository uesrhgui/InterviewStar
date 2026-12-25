package com.interviewstar.identity.model.vo.users;

import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 用户脱敏视图，用于用户详情和分页列表。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class UserVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String userAccount;

    private String userName;

    private String userAvatar;

    private String userProfile;

    private String userRole;

    private String status;

    private LocalDateTime memberExpireAt;

    private LocalDateTime createTime;
}
