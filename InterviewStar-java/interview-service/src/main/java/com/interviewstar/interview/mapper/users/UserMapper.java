package com.interviewstar.interview.mapper.users;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.interview.model.entity.users.User;

/**
 * 用户表只读数据访问接口，仅供 JWT 认证和题库会员权限复核使用。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface UserMapper extends BaseMapper<User> {
}
