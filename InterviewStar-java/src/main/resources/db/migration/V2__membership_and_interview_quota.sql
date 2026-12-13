-- InterviewStar 会员模块迁移 V2。
-- 会员状态按到期时间实时判断，面试额度按月独立记账。

SET NAMES utf8mb4;
SET time_zone = '+08:00';

ALTER TABLE users
    ADD COLUMN member_expire_at DATETIME(3) NULL COMMENT '会员到期时间，空或早于当前时间为非会员'
    AFTER expertise_direction;

ALTER TABLE question_bank
    ADD COLUMN member_only TINYINT NOT NULL DEFAULT 0 COMMENT '是否会员专享，0否，1是'
    AFTER status;

ALTER TABLE question_bank
    ADD CONSTRAINT chk_question_bank_member_only CHECK (member_only IN (0, 1));

ALTER TABLE question_bank
    ADD CONSTRAINT chk_question_bank_system_member_only
        CHECK (member_only = 0 OR owner_type = 'SYSTEM');

ALTER TABLE question_bank
    ADD KEY idx_question_bank_member_only (member_only);

ALTER TABLE question
    ADD COLUMN member_only TINYINT NOT NULL DEFAULT 0 COMMENT '是否会员专享，0否，1是'
    AFTER difficulty;

ALTER TABLE question
    ADD CONSTRAINT chk_question_member_only CHECK (member_only IN (0, 1));

ALTER TABLE question
    ADD CONSTRAINT chk_question_system_member_only
        CHECK (member_only = 0 OR owner_type = 'SYSTEM');

ALTER TABLE question
    ADD KEY idx_question_member_only (member_only);

CREATE TABLE IF NOT EXISTS membership_order (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    order_no VARCHAR(64) NOT NULL COMMENT '平台订单号',
    user_id BIGINT NOT NULL COMMENT '购买用户ID',
    plan_code VARCHAR(32) NOT NULL COMMENT '会员套餐编码快照',
    plan_name VARCHAR(64) NOT NULL COMMENT '会员套餐名称快照',
    amount_fen INT NOT NULL COMMENT '支付金额，单位分',
    duration_days INT NOT NULL COMMENT '会员有效天数快照',
    channel VARCHAR(16) NOT NULL DEFAULT 'MOCK' COMMENT '支付渠道',
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '订单状态',
    provider_trade_no VARCHAR(128) NULL COMMENT '第三方支付交易号',
    paid_at DATETIME(3) NULL COMMENT '支付成功时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
        ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    deleted TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0未删除，1已删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_membership_order_no (order_no),
    KEY idx_membership_order_user_created (user_id, created_at),
    KEY idx_membership_order_status (status, created_at),
    CONSTRAINT fk_membership_order_user
        FOREIGN KEY (user_id) REFERENCES users (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_membership_order_amount CHECK (amount_fen >= 0),
    CONSTRAINT chk_membership_order_duration CHECK (duration_days > 0),
    CONSTRAINT chk_membership_order_channel
        CHECK (channel IN ('MOCK', 'WECHAT', 'ALIPAY')),
    CONSTRAINT chk_membership_order_status
        CHECK (status IN ('PENDING', 'PAID', 'CLOSED', 'REFUNDED'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '会员购买订单表';

CREATE TABLE IF NOT EXISTS interview_quota_usage (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    user_id BIGINT NOT NULL COMMENT '用户ID',
    usage_month DATE NOT NULL COMMENT '额度所属自然月首日',
    used_count INT NOT NULL DEFAULT 0 COMMENT '当月已消费面试次数',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
        ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_interview_quota_user_month (user_id, usage_month),
    KEY idx_interview_quota_month (usage_month),
    CONSTRAINT fk_interview_quota_user
        FOREIGN KEY (user_id) REFERENCES users (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_interview_quota_count CHECK (used_count >= 0)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = 'AI面试月度额度使用表';
