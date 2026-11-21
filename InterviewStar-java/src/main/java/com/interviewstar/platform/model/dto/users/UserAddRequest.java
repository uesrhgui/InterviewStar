package com.interviewstar.platform.model.dto.users;

import java.io.Serializable;
import lombok.Data;

/**
 * 管理员创建用户请求。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class UserAddRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    private String userName;

    private String userAccount;

    private String userAvatar;

    private String userRole;
}
