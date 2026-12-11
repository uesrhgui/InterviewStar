package com.interviewstar.platform.model.dto.users;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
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

    @NotNull(message = "用户 ID 不能为空")
    @Positive(message = "用户 ID 必须大于 0")
    private Long id;

    @Size(max = 128, message = "用户昵称不能超过 128 个字符")
    private String userName;

    @Size(max = 2048, message = "头像地址不能超过 2048 个字符")
    private String userAvatar;

    @Size(max = 1024, message = "用户简介不能超过 1024 个字符")
    private String userProfile;

    @Pattern(regexp = "USER|ADMIN|BAN", message = "用户角色只能是 USER、ADMIN 或 BAN")
    private String userRole;
}
