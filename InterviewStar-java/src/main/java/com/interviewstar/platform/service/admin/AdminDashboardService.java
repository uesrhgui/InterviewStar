package com.interviewstar.platform.service.admin;

import com.interviewstar.platform.model.vo.admin.AdminDashboardVO;

/**
 * 管理员系统总览服务，负责聚合全站核心业务指标。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface AdminDashboardService {

    /**
     * 获取系统总览数据。
     *
     * @return 总览视图
     */
    AdminDashboardVO getOverview();
}
