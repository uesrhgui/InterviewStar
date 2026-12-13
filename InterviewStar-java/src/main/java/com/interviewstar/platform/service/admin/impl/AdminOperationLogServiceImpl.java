package com.interviewstar.platform.service.admin.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.interviewstar.platform.common.exception.ErrorCode;
import com.interviewstar.platform.common.exception.ThrowUtils;
import com.interviewstar.platform.mapper.admin.AdminOperationLogMapper;
import com.interviewstar.platform.model.dto.admin.AdminOperationLogQuery;
import com.interviewstar.platform.model.entity.admin.AdminOperationLog;
import com.interviewstar.platform.model.vo.admin.AdminOperationLogVO;
import com.interviewstar.platform.service.admin.AdminOperationLogService;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 管理员操作日志服务实现，使用独立事务确保日志写入不改变原业务事务结果。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
public class AdminOperationLogServiceImpl
        extends ServiceImpl<AdminOperationLogMapper, AdminOperationLog>
        implements AdminOperationLogService {

    /**
     * 在独立事务中写入不可变的管理员操作日志。
     *
     * @param log 操作日志
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void record(AdminOperationLog log) {
        ThrowUtils.throwIf(log == null || log.getAdminId() == null
                || StringUtils.isBlank(log.getAdminAccount())
                || StringUtils.isBlank(log.getAction())
                || StringUtils.isBlank(log.getResourceType())
                || StringUtils.isBlank(log.getDescription()), ErrorCode.PARAMS_ERROR);
        if (log.getCreatedAt() == null) {
            log.setCreatedAt(LocalDateTime.now());
        }
        if (log.getDurationMs() == null) {
            log.setDurationMs(0L);
        }
        ThrowUtils.throwIf(!this.save(log), ErrorCode.OPERATION_ERROR, "管理员操作日志写入失败");
    }

    /**
     * 按管理员、操作、资源、结果、资源 ID 和日期范围分页查询日志。
     *
     * @param query 查询请求
     * @return 操作日志分页
     */
    @Override
    public Page<AdminOperationLogVO> page(AdminOperationLogQuery query) {
        AdminOperationLogQuery effective = query == null ? new AdminOperationLogQuery() : query;
        ThrowUtils.throwIf(effective.getCurrent() < 1 || effective.getPageSize() < 1
                || effective.getPageSize() > 100, ErrorCode.PARAMS_ERROR);
        ThrowUtils.throwIf(effective.getStartDate() != null && effective.getEndDate() != null
                && effective.getStartDate().isAfter(effective.getEndDate()), ErrorCode.PARAMS_ERROR,
                "开始日期不能晚于结束日期");
        QueryWrapper<AdminOperationLog> wrapper = new QueryWrapper<>();
        wrapper.like(StringUtils.isNotBlank(effective.getAdminAccount()),
                        "admin_account", effective.getAdminAccount())
                .eq(StringUtils.isNotBlank(effective.getAction()), "action", effective.getAction())
                .eq(StringUtils.isNotBlank(effective.getResourceType()),
                        "resource_type", effective.getResourceType())
                .eq(StringUtils.isNotBlank(effective.getResultStatus()),
                        "result_status", effective.getResultStatus())
                .eq(StringUtils.isNotBlank(effective.getResourceId()),
                        "resource_id", effective.getResourceId());
        if (StringUtils.isNotBlank(effective.getKeyword())) {
            wrapper.and(condition -> condition
                    .like("description", effective.getKeyword())
                    .or().like("admin_account", effective.getKeyword())
                    .or().like("request_path", effective.getKeyword())
                    .or().like("trace_id", effective.getKeyword()));
        }
        if (effective.getStartDate() != null) {
            wrapper.ge("created_at", effective.getStartDate().atStartOfDay());
        }
        if (effective.getEndDate() != null) {
            wrapper.lt("created_at", effective.getEndDate().plusDays(1).atStartOfDay());
        }
        wrapper.orderByDesc("created_at").orderByDesc("id");
        Page<AdminOperationLog> page = this.page(
                new Page<>(effective.getCurrent(), effective.getPageSize()), wrapper);
        Page<AdminOperationLogVO> result = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        result.setRecords(page.getRecords().stream().map(this::toVO).toList());
        return result;
    }

    /**
     * 查询最近若干条日志，供总览最近动态使用。
     *
     * @param limit 最大条数
     * @return 最近操作日志
     */
    @Override
    public List<AdminOperationLogVO> recent(int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 50));
        Page<AdminOperationLog> page = this.page(new Page<>(1, safeLimit, false),
                new QueryWrapper<AdminOperationLog>().orderByDesc("created_at").orderByDesc("id"));
        return page.getRecords().stream().map(this::toVO).toList();
    }

    /**
     * 按时间范围和结果状态统计日志数量。
     *
     * @param startInclusive 开始时间，可为空
     * @param endExclusive 结束时间，可为空
     * @param resultStatus 结果状态，为空时统计全部
     * @return 日志数量
     */
    @Override
    public long count(LocalDateTime startInclusive, LocalDateTime endExclusive, String resultStatus) {
        QueryWrapper<AdminOperationLog> wrapper = new QueryWrapper<>();
        wrapper.ge(startInclusive != null, "created_at", startInclusive)
                .lt(endExclusive != null, "created_at", endExclusive)
                .eq(StringUtils.isNotBlank(resultStatus), "result_status", resultStatus);
        return this.count(wrapper);
    }

    /**
     * 将操作日志实体转换为视图。
     *
     * @param log 操作日志实体
     * @return 操作日志视图
     */
    private AdminOperationLogVO toVO(AdminOperationLog log) {
        AdminOperationLogVO view = new AdminOperationLogVO();
        BeanUtils.copyProperties(log, view);
        return view;
    }
}
