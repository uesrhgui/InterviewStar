package com.interviewstar.admin.service.admin.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.interviewstar.admin.config.PlatformProperties;
import com.interviewstar.admin.mapper.interviews.InterviewSessionMapper;
import com.interviewstar.admin.mapper.membership.MembershipOrderMapper;
import com.interviewstar.admin.mapper.questions.QuestionBankMapper;
import com.interviewstar.admin.mapper.questions.QuestionImportTaskMapper;
import com.interviewstar.admin.mapper.questions.QuestionMapper;
import com.interviewstar.admin.mapper.reports.InterviewReportMapper;
import com.interviewstar.admin.mapper.reports.UserWeakPointMapper;
import com.interviewstar.admin.mapper.users.UserMapper;
import com.interviewstar.admin.model.vo.admin.AdminDashboardVO;
import com.interviewstar.admin.service.admin.AdminOperationLogService;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Admin 系统总览短期缓存单元测试。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class AdminDashboardCacheTest {

    /**
     * 验证 TTL 大于 0 时重复调用命中缓存且只查询一次底层表，TTL 为 0 时每次实时查询。
     */
    @Test
    void cachesOverviewWithinTtlAndBypassesWhenZero() {
        UserMapper userMapper = mock(UserMapper.class);
        QuestionBankMapper bankMapper = mock(QuestionBankMapper.class);
        QuestionMapper questionMapper = mock(QuestionMapper.class);
        InterviewSessionMapper sessionMapper = mock(InterviewSessionMapper.class);
        InterviewReportMapper reportMapper = mock(InterviewReportMapper.class);
        UserWeakPointMapper weakPointMapper = mock(UserWeakPointMapper.class);
        MembershipOrderMapper orderMapper = mock(MembershipOrderMapper.class);
        QuestionImportTaskMapper importMapper = mock(QuestionImportTaskMapper.class);
        AdminOperationLogService logService = mock(AdminOperationLogService.class);

        when(userMapper.selectCount(any())).thenReturn(10L);
        when(bankMapper.selectCount(any())).thenReturn(5L);
        when(questionMapper.selectCount(any())).thenReturn(20L);
        when(sessionMapper.selectCount(any())).thenReturn(3L);
        when(reportMapper.selectCount(any())).thenReturn(2L);
        when(weakPointMapper.selectCount(any())).thenReturn(1L);
        when(orderMapper.selectCount(any())).thenReturn(1L);
        when(orderMapper.sumPaidAmountFen()).thenReturn(1990L);
        when(orderMapper.sumPaidAmountFenBetween(any(), any())).thenReturn(1990L);
        when(importMapper.selectCount(any())).thenReturn(1L);
        when(logService.count(any(), any(), any())).thenReturn(4L);
        when(logService.recent(8)).thenReturn(List.of());

        PlatformProperties properties = new PlatformProperties();
        properties.getAdmin().setOverviewCacheTtl(Duration.ofSeconds(30));

        AdminDashboardServiceImpl service = new AdminDashboardServiceImpl(
                userMapper, bankMapper, questionMapper, sessionMapper, reportMapper,
                weakPointMapper, orderMapper, importMapper, logService, properties);

        AdminDashboardVO first = service.getOverview();
        AdminDashboardVO second = service.getOverview();
        assertThat(second).isSameAs(first);
        assertThat(second.getGeneratedAt()).isEqualTo(first.getGeneratedAt());
        verify(orderMapper, times(1)).sumPaidAmountFen();

        properties.getAdmin().setOverviewCacheTtl(Duration.ZERO);
        service.getOverview();
        verify(orderMapper, times(2)).sumPaidAmountFen();
    }
}
