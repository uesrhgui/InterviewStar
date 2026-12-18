package com.interviewstar.rag.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.rag.model.entity.RagUser;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户只读 Mapper，用于会员权限复核。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface RagUserMapper extends BaseMapper<RagUser> {
}
