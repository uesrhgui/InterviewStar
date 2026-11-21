package com.interviewstar.platform.model.dto.users;

import com.interviewstar.platform.common.page.PageRequest;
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

    private String userName;

    private String userProfile;

    private String userRole;
}
