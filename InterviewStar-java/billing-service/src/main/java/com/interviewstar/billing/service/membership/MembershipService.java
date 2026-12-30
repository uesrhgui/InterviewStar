package com.interviewstar.billing.service.membership;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.interviewstar.billing.model.entity.users.User;
import com.interviewstar.billing.model.vo.membership.MembershipOrderVO;
import com.interviewstar.billing.model.vo.membership.MembershipStatusVO;
import com.interviewstar.contracts.billing.BillingOrderDTO;

/**
 * 会员订单服务，负责创建待支付订单、查询本人订单历史、模拟支付回调与内部订单状态查询。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface MembershipService {

    /**
     * 按服务端配置的套餐创建待支付订单。
     *
     * @param user 当前用户
     * @param planCode 套餐编码
     * @return 订单视图
     */
    MembershipOrderVO createOrder(User user, String planCode);

    /**
     * 分页查询当前登录用户本人的会员订单记录，按创建时间倒序返回。
     *
     * @param user 当前登录用户
     * @param page 页码，从 1 开始
     * @param size 每页条数，上限 50
     * @param status 可选订单状态筛选
     * @return 会员订单视图分页
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    Page<MembershipOrderVO> listOrders(User user, int page, int size, String status);

    /**
     * 执行模拟支付回调并幂等延长会员有效期。
     *
     * @param user 当前用户
     * @param orderNo 平台订单号
     * @return 更新后的会员与额度状态
     */
    MembershipStatusVO mockPay(User user, String orderNo);

    /**
     * 按订单号查询只读状态，供 Billing 内部契约调用方使用。
     *
     * @param orderNo 平台订单号
     * @return 订单只读状态
     */
    BillingOrderDTO getOrder(String orderNo);
}
