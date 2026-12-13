package com.interviewstar.platform.service.admin;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.interviewstar.platform.model.dto.admin.AdminOperationLogQuery;
import com.interviewstar.platform.model.entity.admin.AdminOperationLog;
import com.interviewstar.platform.model.vo.admin.AdminOperationLogVO;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 管理员操作日志服务，负责日志写入、分页查询和总览统计。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface AdminOperationLogService {

    /**
     * 在独立事务中写入一条管理员操作日志。
     *
     * @param log 操作日志
     */
    void record(AdminOperationLog log);

    /**
     * 按筛选条件分页查询管理员操作日志。
     *
     * @param query 查询请求
     * @return 操作日志分页
     */
    Page<AdminOperationLogVO> page(AdminOperationLogQuery query);

    /**
     * 查询最近若干条管理员操作日志。
     *
     * @param limit 最大条数
     * @return 最近操作日志
     */
    List<AdminOperationLogVO> recent(int limit);

    /**
     * 统计指定时间与结果状态范围内的操作日志数量。
     *
     * @param startInclusive 开始时间，可为空
     * @param endExclusive 结束时间，可为空
     * @param resultStatus 结果状态，为空时统计全部
     * @return 日志数量
     */
    long count(LocalDateTime startInclusive, LocalDateTime endExclusive, String resultStatus);
}
