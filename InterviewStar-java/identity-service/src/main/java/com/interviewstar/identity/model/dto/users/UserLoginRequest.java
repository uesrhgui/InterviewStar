package com.interviewstar.identity.model.dto.users;

import java.io.Serializable;
import lombok.Data;

/**
 * 用户登录请求，沿用答案宇宙的用户账号和密码字段。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class UserLoginRequest implements Serializable {

    private static final long serialVersionUID = 3191241716373120793L;

    private String userAccount;

    private String userPassword;
}
