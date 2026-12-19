package com.interviewstar.interview.mapper.reports;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.interview.model.entity.reports.UserWeakPoint;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户薄弱点 Mapper，供面试规划只读查询及 Phase 8 领域服务复用。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface UserWeakPointMapper extends BaseMapper<UserWeakPoint> {
}
