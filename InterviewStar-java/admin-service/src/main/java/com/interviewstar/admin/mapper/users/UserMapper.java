package com.interviewstar.admin.mapper.users;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.admin.model.entity.users.User;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户只读 Mapper，提供登录态校验和用户指标统计。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface UserMapper extends BaseMapper<User> {
}
