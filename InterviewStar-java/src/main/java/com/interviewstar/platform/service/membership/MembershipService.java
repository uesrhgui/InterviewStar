package com.interviewstar.platform.service.membership;

import com.interviewstar.platform.model.entity.users.User;
import com.interviewstar.platform.model.vo.membership.MembershipOrderVO;
import com.interviewstar.platform.model.vo.membership.MembershipStatusVO;

/**
 * 会员服务，统一处理会员权益、模拟支付订单和 AI 面试月度额度。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface MembershipService {

    /**
     * 查询指定用户的会员状态和当前自然月面试额度。
     *
     * @param user 当前用户
     * @return 会员与额度状态
     */
    MembershipStatusVO getStatus(User user);

    /**
     * 按服务端套餐创建待支付会员订单。
     *
     * @param user 当前用户
     * @param planCode 套餐编码
     * @return 订单视图
     */
    MembershipOrderVO createOrder(User user, String planCode);

    /**
     * 在本地模拟支付回调并幂等延长会员有效期。
     *
     * @param user 当前用户
     * @param orderNo 平台订单号
     * @return 更新后的会员与额度状态
     */
    MembershipStatusVO mockPay(User user, String orderNo);

    /**
     * 判断用户当前是否拥有会员内容权益，管理员始终视为拥有。
     *
     * @param user 当前用户，可为空
     * @return 可访问会员内容时返回 true
     */
    boolean hasMemberAccess(User user);

    /**
     * 在当前事务内消费一次面试月度额度，管理员不消费。
     *
     * @param userId 当前用户 ID
     */
    void consumeInterviewQuota(Long userId);
}
