package com.interviewstar.platform.model.dto.users;

import java.io.Serializable;
import lombok.Data;

/**
 * 用户修改密码请求，包含原密码、新密码和确认新密码。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class UserPasswordUpdateRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    private String oldPassword;

    private String newPassword;

    private String checkPassword;
}
