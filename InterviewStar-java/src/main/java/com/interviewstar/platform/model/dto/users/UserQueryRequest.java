package com.interviewstar.platform.model.dto.users;

import com.interviewstar.platform.common.page.PageRequest;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.io.Serializable;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 用户分页查询请求，保留当前数据库支持的筛选条件。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class UserQueryRequest extends PageRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    @Size(max = 50, message = "用户账号不能超过 50 个字符")
    private String userAccount;

    @Size(max = 128, message = "用户昵称不能超过 128 个字符")
    private String userName;

    @Size(max = 1024, message = "用户简介不能超过 1024 个字符")
    private String userProfile;

    @Pattern(regexp = "USER|ADMIN|BAN", message = "用户角色只能是 USER、ADMIN 或 BAN")
    private String userRole;
}
