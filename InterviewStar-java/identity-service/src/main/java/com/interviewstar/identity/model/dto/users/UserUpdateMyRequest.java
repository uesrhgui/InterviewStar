package com.interviewstar.identity.model.dto.users;

import java.io.Serializable;
import lombok.Data;

/**
 * 用户更新个人昵称、头像和简介请求。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class UserUpdateMyRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    private String userName;

    private String userAvatar;

    private String userProfile;
}
