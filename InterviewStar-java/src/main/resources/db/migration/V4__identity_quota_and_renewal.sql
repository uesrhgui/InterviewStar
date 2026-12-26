-- InterviewStar Identity 幂等续期与面试额度预占迁移 V4。
-- 为跨服务会员续期与面试额度预占/确认/释放提供持久化幂等与补偿依据。

SET NAMES utf8mb4;
SET time_zone = '+08:00';

CREATE TABLE IF NOT EXISTS membership_renewal_log (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    idempotency_key VARCHAR(128) NOT NULL COMMENT '续期唯一幂等键，通常为平台订单号',
    user_id BIGINT NOT NULL COMMENT '目标用户ID',
    source VARCHAR(32) NOT NULL COMMENT '续期来源标识，如 MOCK/WECHAT/ALIPAY',
    duration_days INT NOT NULL COMMENT '本次顺延天数',
    previous_expire_at DATETIME(3) NULL COMMENT '续期前的会员到期时间',
    new_expire_at DATETIME(3) NOT NULL COMMENT '续期后的会员到期时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_membership_renewal_idempotency (idempotency_key),
    KEY idx_membership_renewal_user_created (user_id, created_at),
    CONSTRAINT fk_membership_renewal_user
        FOREIGN KEY (user_id) REFERENCES users (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_membership_renewal_duration CHECK (duration_days > 0)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '会员续期幂等日志表';

CREATE TABLE IF NOT EXISTS interview_quota_reservation (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    reservation_key VARCHAR(128) NOT NULL COMMENT '额度预占唯一幂等键',
    user_id BIGINT NOT NULL COMMENT '目标用户ID',
    usage_month DATE NOT NULL COMMENT '额度所属自然月首日',
    status VARCHAR(16) NOT NULL COMMENT '预占状态：RESERVED/CONFIRMED/RELEASED/BYPASSED',
    counted TINYINT NOT NULL DEFAULT 1 COMMENT '是否计入月额度计数，0否，1是',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
        ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_interview_quota_reservation_key (reservation_key),
    KEY idx_interview_quota_reservation_user_month (user_id, usage_month, status),
    CONSTRAINT fk_interview_quota_reservation_user
        FOREIGN KEY (user_id) REFERENCES users (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_interview_quota_reservation_status
        CHECK (status IN ('RESERVED', 'CONFIRMED', 'RELEASED', 'BYPASSED')),
    CONSTRAINT chk_interview_quota_reservation_counted CHECK (counted IN (0, 1))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '面试月度额度预占与补偿表';
