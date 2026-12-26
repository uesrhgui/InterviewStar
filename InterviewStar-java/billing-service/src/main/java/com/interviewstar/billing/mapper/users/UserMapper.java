package com.interviewstar.billing.mapper.users;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.billing.model.entity.users.User;

/**
 * 用户表只读数据访问接口，仅供 JWT 认证与当前用户状态校验使用。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface UserMapper extends BaseMapper<User> {
}
