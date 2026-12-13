package com.interviewstar.platform.model.vo.admin;

import java.time.LocalDateTime;
import java.util.List;
import lombok.Data;

/**
 * 管理员系统总览视图，聚合用户、会员、内容、面试、导入与审计数据。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class AdminDashboardVO {

    private UserOverview users;

    private ContentOverview content;

    private InterviewOverview interviews;

    private MembershipOverview membership;

    private ImportOverview imports;

    private AuditOverview audit;

    private PlatformOverview platform;

    private List<AdminOperationLogVO> recentOperations;

    private LocalDateTime generatedAt;

    /**
     * 用户与会员人数概览。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Data
    public static class UserOverview {
        private Long total;
        private Long active;
        private Long disabled;
        private Long admins;
        private Long vip;
        private Long expiredVip;
        private Long banned;
        private Long newThisMonth;
    }

    /**
     * 题库与题目内容概览。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Data
    public static class ContentOverview {
        private Long totalBanks;
        private Long officialBanks;
        private Long personalBanks;
        private Long readyBanks;
        private Long draftBanks;
        private Long memberBanks;
        private Long totalQuestions;
        private Long officialQuestions;
        private Long personalQuestions;
        private Long memberQuestions;
        private Long newBanksThisMonth;
        private Long newQuestionsThisMonth;
    }

    /**
     * AI 面试与报告概览。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Data
    public static class InterviewOverview {
        private Long total;
        private Long thisMonth;
        private Long active;
        private Long completed;
        private Long terminated;
        private Long interrupted;
        private Long failed;
        private Long reports;
        private Long weakPoints;
    }

    /**
     * 会员订单与模拟收入概览，金额单位统一为分。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Data
    public static class MembershipOverview {
        private Long vipUsers;
        private Double conversionRate;
        private Long paidOrders;
        private Long paidOrdersThisMonth;
        private Long paidRevenueFen;
        private Long paidRevenueThisMonthFen;
        private Long pendingOrders;
    }

    /**
     * 文件导入任务概览。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Data
    public static class ImportOverview {
        private Long total;
        private Long processing;
        private Long success;
        private Long partialSuccess;
        private Long failed;
    }

    /**
     * 管理员操作日志概览。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Data
    public static class AuditOverview {
        private Long total;
        private Long today;
        private Long thisMonth;
        private Long failedToday;
    }

    /**
     * 当前会员与模拟支付配置概览。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Data
    public static class PlatformOverview {
        private Integer freeMonthlyInterviews;
        private Integer memberMonthlyInterviews;
        private Integer registrationGiftDays;
        private boolean mockPaymentEnabled;
    }
}
