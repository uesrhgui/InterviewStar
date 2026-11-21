package com.interviewstar.platform.model.dto.users;

import java.io.Serializable;
import lombok.Data;

/**
 * 用户注册请求体，沿用答案宇宙的账号、密码和确认密码字段。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class UserRegisterRequest implements Serializable {

    private static final long serialVersionUID = 3191241716373120793L;

    private String userAccount;

    private String userPassword;

    private String checkPassword;
}
