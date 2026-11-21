package com.interviewstar.platform.model.dto.users;

import java.io.Serializable;
import lombok.Data;

/**
 * 管理员更新用户资料和角色请求。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class UserUpdateRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String userName;

    private String userAvatar;

    private String userProfile;

    private String userRole;
}
