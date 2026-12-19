package com.interviewstar.billing.mapper.membership;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.billing.model.entity.membership.InterviewQuotaUsage;
import org.apache.ibatis.annotations.Mapper;

/**
 * 面试月度额度只读 Mapper，仅用于模拟支付响应保持会员状态字段兼容。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface InterviewQuotaUsageMapper extends BaseMapper<InterviewQuotaUsage> {
}
