package com.interviewstar.platform.model.dto.users;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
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

    @Size(max = 128, message = "用户昵称不能超过 128 个字符")
    private String userName;

    @NotBlank(message = "用户账号不能为空")
    @Size(min = 4, max = 50, message = "用户账号长度应为 4 至 50 个字符")
    private String userAccount;

    @Size(max = 2048, message = "头像地址不能超过 2048 个字符")
    private String userAvatar;

    @Pattern(regexp = "USER|ADMIN|BAN", message = "用户角色只能是 USER、ADMIN 或 BAN")
    private String userRole;
}
