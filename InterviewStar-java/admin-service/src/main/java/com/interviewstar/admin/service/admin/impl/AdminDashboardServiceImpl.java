package com.interviewstar.admin.service.admin.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.interviewstar.admin.config.PlatformProperties;
import com.interviewstar.admin.mapper.interviews.InterviewSessionMapper;
import com.interviewstar.admin.mapper.membership.MembershipOrderMapper;
import com.interviewstar.admin.mapper.questions.QuestionBankMapper;
import com.interviewstar.admin.mapper.questions.QuestionImportTaskMapper;
import com.interviewstar.admin.mapper.questions.QuestionMapper;
import com.interviewstar.admin.mapper.reports.InterviewReportMapper;
import com.interviewstar.admin.mapper.reports.UserWeakPointMapper;
import com.interviewstar.admin.mapper.users.UserMapper;
import com.interviewstar.admin.model.entity.interviews.InterviewSession;
import com.interviewstar.admin.model.entity.membership.MembershipOrder;
import com.interviewstar.admin.model.entity.questions.Question;
import com.interviewstar.admin.model.entity.questions.QuestionBank;
import com.interviewstar.admin.model.entity.questions.QuestionImportTask;
import com.interviewstar.admin.model.entity.reports.UserWeakPoint;
import com.interviewstar.admin.model.entity.users.User;
import com.interviewstar.admin.model.vo.admin.AdminDashboardVO;
import com.interviewstar.admin.service.admin.AdminDashboardService;
import com.interviewstar.admin.service.admin.AdminOperationLogService;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 管理员系统总览服务实现，以共享 MySQL 当前事实实时聚合关键业务指标。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class AdminDashboardServiceImpl implements AdminDashboardService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final List<String> ACTIVE_INTERVIEW_STATUSES =
            List.of("INIT", "PLANNING", "INTERVIEWING", "EVALUATING");
    private static final List<String> PROCESSING_IMPORT_STATUSES =
            List.of("PENDING", "EXTRACTING", "PARSING", "PERSISTING", "INDEXING");

    private final UserMapper userMapper;
    private final QuestionBankMapper questionBankMapper;
    private final QuestionMapper questionMapper;
    private final InterviewSessionMapper interviewSessionMapper;
    private final InterviewReportMapper interviewReportMapper;
    private final UserWeakPointMapper userWeakPointMapper;
    private final MembershipOrderMapper membershipOrderMapper;
    private final QuestionImportTaskMapper questionImportTaskMapper;
    private final AdminOperationLogService operationLogService;
    private final PlatformProperties properties;
    private final Object cacheLock = new Object();
    private volatile CachedOverview cachedOverview;

    /**
     * 聚合用户、内容、面试、会员、导入和审计指标并返回总览；配置 TTL 时命中进程内短期缓存。
     *
     * @return 系统总览
     */
    @Override
    @Transactional(readOnly = true)
    public AdminDashboardVO getOverview() {
        Duration ttl = properties.getAdmin().getOverviewCacheTtl();
        if (ttl == null || ttl.isZero() || ttl.isNegative()) {
            return computeOverview();
        }
        long nowNanos = System.nanoTime();
        CachedOverview snapshot = cachedOverview;
        if (snapshot != null && nowNanos < snapshot.expiresAtNanos()) {
            return snapshot.value();
        }
        synchronized (cacheLock) {
            nowNanos = System.nanoTime();
            snapshot = cachedOverview;
            if (snapshot != null && nowNanos < snapshot.expiresAtNanos()) {
                return snapshot.value();
            }
            AdminDashboardVO fresh = computeOverview();
            cachedOverview = new CachedOverview(fresh, System.nanoTime() + ttl.toNanos());
            return fresh;
        }
    }

    /**
     * 实时查询共享 MySQL 聚合全部总览指标。
     *
     * @return 系统总览
     */
    private AdminDashboardVO computeOverview() {
        LocalDateTime now = LocalDateTime.now(BUSINESS_ZONE);
        LocalDate today = now.toLocalDate();
        LocalDateTime todayStart = today.atStartOfDay();
        LocalDateTime tomorrowStart = today.plusDays(1).atStartOfDay();
        LocalDateTime monthStart = today.withDayOfMonth(1).atStartOfDay();
        LocalDateTime nextMonthStart = today.withDayOfMonth(1).plusMonths(1).atStartOfDay();

        AdminDashboardVO view = new AdminDashboardVO();
        view.setUsers(buildUserOverview(now, monthStart, nextMonthStart));
        view.setContent(buildContentOverview(monthStart, nextMonthStart));
        view.setInterviews(buildInterviewOverview(monthStart, nextMonthStart));
        view.setMembership(buildMembershipOverview(view.getUsers().getVip(), monthStart, nextMonthStart));
        view.setImports(buildImportOverview());
        view.setAudit(buildAuditOverview(todayStart, tomorrowStart, monthStart, nextMonthStart));
        view.setPlatform(buildPlatformOverview());
        view.setRecentOperations(operationLogService.recent(8));
        view.setGeneratedAt(now);
        return view;
    }

    /**
     * 统计用户、会员、管理员和禁用账号数量。
     *
     * @param now 当前时间
     * @param monthStart 本月开始时间
     * @param nextMonthStart 下月开始时间
     * @return 用户概览
     */
    private AdminDashboardVO.UserOverview buildUserOverview(LocalDateTime now, LocalDateTime monthStart,
            LocalDateTime nextMonthStart) {
        AdminDashboardVO.UserOverview users = new AdminDashboardVO.UserOverview();
        users.setTotal(userMapper.selectCount(new QueryWrapper<>()));
        users.setActive(userMapper.selectCount(new QueryWrapper<User>().eq("status", "ENABLED")));
        users.setDisabled(userMapper.selectCount(new QueryWrapper<User>().eq("status", "DISABLED")));
        users.setAdmins(userMapper.selectCount(new QueryWrapper<User>().eq("role", "ADMIN")));
        users.setBanned(userMapper.selectCount(new QueryWrapper<User>().eq("role", "BAN")));
        users.setVip(userMapper.selectCount(new QueryWrapper<User>()
                .eq("role", "USER").gt("member_expire_at", now)));
        users.setExpiredVip(userMapper.selectCount(new QueryWrapper<User>()
                .eq("role", "USER").isNotNull("member_expire_at").le("member_expire_at", now)));
        users.setNewThisMonth(userMapper.selectCount(new QueryWrapper<User>()
                .ge("created_at", monthStart).lt("created_at", nextMonthStart)));
        return users;
    }

    /**
     * 统计题库、题目和会员专享内容数量。
     *
     * @param monthStart 本月开始时间
     * @param nextMonthStart 下月开始时间
     * @return 内容概览
     */
    private AdminDashboardVO.ContentOverview buildContentOverview(LocalDateTime monthStart,
            LocalDateTime nextMonthStart) {
        AdminDashboardVO.ContentOverview content = new AdminDashboardVO.ContentOverview();
        content.setTotalBanks(questionBankMapper.selectCount(new QueryWrapper<>()));
        content.setOfficialBanks(questionBankMapper.selectCount(new QueryWrapper<QuestionBank>()
                .eq("owner_type", "SYSTEM")));
        content.setPersonalBanks(questionBankMapper.selectCount(new QueryWrapper<QuestionBank>()
                .eq("owner_type", "USER")));
        content.setReadyBanks(questionBankMapper.selectCount(new QueryWrapper<QuestionBank>()
                .eq("status", "READY")));
        content.setDraftBanks(questionBankMapper.selectCount(new QueryWrapper<QuestionBank>()
                .eq("status", "DRAFT")));
        content.setMemberBanks(questionBankMapper.selectCount(new QueryWrapper<QuestionBank>()
                .eq("member_only", true)));
        content.setTotalQuestions(questionMapper.selectCount(new QueryWrapper<>()));
        content.setOfficialQuestions(questionMapper.selectCount(new QueryWrapper<Question>()
                .eq("owner_type", "SYSTEM")));
        content.setPersonalQuestions(questionMapper.selectCount(new QueryWrapper<Question>()
                .eq("owner_type", "USER")));
        content.setMemberQuestions(questionMapper.selectCount(new QueryWrapper<Question>()
                .eq("member_only", true)));
        content.setNewBanksThisMonth(questionBankMapper.selectCount(new QueryWrapper<QuestionBank>()
                .ge("created_at", monthStart).lt("created_at", nextMonthStart)));
        content.setNewQuestionsThisMonth(questionMapper.selectCount(new QueryWrapper<Question>()
                .ge("created_at", monthStart).lt("created_at", nextMonthStart)));
        return content;
    }

    /**
     * 统计面试状态、报告和薄弱点数量。
     *
     * @param monthStart 本月开始时间
     * @param nextMonthStart 下月开始时间
     * @return 面试概览
     */
    private AdminDashboardVO.InterviewOverview buildInterviewOverview(LocalDateTime monthStart,
            LocalDateTime nextMonthStart) {
        AdminDashboardVO.InterviewOverview interviews = new AdminDashboardVO.InterviewOverview();
        interviews.setTotal(interviewSessionMapper.selectCount(new QueryWrapper<>()));
        interviews.setThisMonth(interviewSessionMapper.selectCount(new QueryWrapper<InterviewSession>()
                .ge("created_at", monthStart).lt("created_at", nextMonthStart)));
        interviews.setActive(interviewSessionMapper.selectCount(new QueryWrapper<InterviewSession>()
                .in("status", ACTIVE_INTERVIEW_STATUSES)));
        interviews.setCompleted(interviewSessionMapper.selectCount(new QueryWrapper<InterviewSession>()
                .eq("status", "COMPLETED")));
        interviews.setTerminated(interviewSessionMapper.selectCount(new QueryWrapper<InterviewSession>()
                .eq("status", "TERMINATED")));
        interviews.setInterrupted(interviewSessionMapper.selectCount(new QueryWrapper<InterviewSession>()
                .eq("status", "INTERRUPTED")));
        interviews.setFailed(interviewSessionMapper.selectCount(new QueryWrapper<InterviewSession>()
                .eq("status", "FAILED")));
        interviews.setReports(interviewReportMapper.selectCount(new QueryWrapper<>()));
        interviews.setWeakPoints(userWeakPointMapper.selectCount(new QueryWrapper<UserWeakPoint>()));
        return interviews;
    }

    /**
     * 统计会员订单、模拟支付收入和待支付订单。
     *
     * @param vipUsers 当前有效会员数
     * @param monthStart 本月开始时间
     * @param nextMonthStart 下月开始时间
     * @return 会员概览
     */
    private AdminDashboardVO.MembershipOverview buildMembershipOverview(Long vipUsers, LocalDateTime monthStart,
            LocalDateTime nextMonthStart) {
        AdminDashboardVO.MembershipOverview membership = new AdminDashboardVO.MembershipOverview();
        Long totalUsers = userMapper.selectCount(new QueryWrapper<>());
        membership.setVipUsers(vipUsers);
        membership.setConversionRate(totalUsers == 0 ? 0D
                : Math.round(vipUsers * 1000D / totalUsers) / 10D);
        membership.setPaidOrders(membershipOrderMapper.selectCount(new QueryWrapper<MembershipOrder>()
                .eq("status", "PAID")));
        membership.setPaidOrdersThisMonth(membershipOrderMapper.selectCount(
                new QueryWrapper<MembershipOrder>().eq("status", "PAID")
                        .ge("paid_at", monthStart).lt("paid_at", nextMonthStart)));
        membership.setPaidRevenueFen(membershipOrderMapper.sumPaidAmountFen());
        membership.setPaidRevenueThisMonthFen(
                membershipOrderMapper.sumPaidAmountFenBetween(monthStart, nextMonthStart));
        membership.setPendingOrders(membershipOrderMapper.selectCount(new QueryWrapper<MembershipOrder>()
                .eq("status", "PENDING")));
        return membership;
    }

    /**
     * 统计导入任务总量和各状态数量。
     *
     * @return 导入概览
     */
    private AdminDashboardVO.ImportOverview buildImportOverview() {
        AdminDashboardVO.ImportOverview imports = new AdminDashboardVO.ImportOverview();
        imports.setTotal(questionImportTaskMapper.selectCount(new QueryWrapper<>()));
        imports.setProcessing(questionImportTaskMapper.selectCount(new QueryWrapper<QuestionImportTask>()
                .in("status", PROCESSING_IMPORT_STATUSES)));
        imports.setSuccess(questionImportTaskMapper.selectCount(new QueryWrapper<QuestionImportTask>()
                .eq("status", "SUCCESS")));
        imports.setPartialSuccess(questionImportTaskMapper.selectCount(new QueryWrapper<QuestionImportTask>()
                .eq("status", "PARTIAL_SUCCESS")));
        imports.setFailed(questionImportTaskMapper.selectCount(new QueryWrapper<QuestionImportTask>()
                .eq("status", "FAILED")));
        return imports;
    }

    /**
     * 统计操作日志总量、今日、本月和今日失败数量。
     *
     * @param todayStart 今日开始时间
     * @param tomorrowStart 明日开始时间
     * @param monthStart 本月开始时间
     * @param nextMonthStart 下月开始时间
     * @return 审计概览
     */
    private AdminDashboardVO.AuditOverview buildAuditOverview(LocalDateTime todayStart,
            LocalDateTime tomorrowStart, LocalDateTime monthStart, LocalDateTime nextMonthStart) {
        AdminDashboardVO.AuditOverview audit = new AdminDashboardVO.AuditOverview();
        audit.setTotal(operationLogService.count(null, null, null));
        audit.setToday(operationLogService.count(todayStart, tomorrowStart, null));
        audit.setThisMonth(operationLogService.count(monthStart, nextMonthStart, null));
        audit.setFailedToday(operationLogService.count(todayStart, tomorrowStart, "FAILED"));
        return audit;
    }

    /**
     * 返回当前会员配置快照。
     *
     * @return 配置概览
     */
    private AdminDashboardVO.PlatformOverview buildPlatformOverview() {
        PlatformProperties.Membership membership = properties.getMembership();
        AdminDashboardVO.PlatformOverview platform = new AdminDashboardVO.PlatformOverview();
        platform.setFreeMonthlyInterviews(membership.getFreeMonthlyInterviews());
        platform.setMemberMonthlyInterviews(membership.getMemberMonthlyInterviews());
        platform.setRegistrationGiftDays(membership.getRegistrationGiftDays());
        platform.setMockPaymentEnabled(membership.isMockPaymentEnabled());
        return platform;
    }

    /**
     * 总览缓存快照。
     *
     * @param value 总览结果
     * @param expiresAtNanos 过期纳秒时间戳
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private record CachedOverview(AdminDashboardVO value, long expiresAtNanos) {
    }
}
