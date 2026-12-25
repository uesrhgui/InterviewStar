package com.interviewstar.identity.service.membership;

import com.interviewstar.identity.model.entity.users.User;
import com.interviewstar.identity.model.vo.membership.MembershipStatusVO;

/**
 * 会员状态查询服务，计算会员有效期和当前自然月面试额度快照。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface MembershipStatusService {

    /**
     * 查询指定用户的会员与月度面试额度状态。
     *
     * @param user 当前登录用户
     * @return 会员与额度状态
     */
    MembershipStatusVO getStatus(User user);
}
