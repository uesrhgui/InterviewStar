-- InterviewStar 前端扩展能力后端适配迁移 V5。
-- 新增用户求职冲刺目标表、用户题目练习状态与笔记表，并为面试会话与评估报告扩展可选配置与复习打卡字段。

SET NAMES utf8mb4;
SET time_zone = '+08:00';

CREATE TABLE IF NOT EXISTS user_study_goal (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    user_id BIGINT NOT NULL COMMENT '所属用户ID',
    target_role VARCHAR(128) NOT NULL COMMENT '目标求职岗位方向',
    target_date DATE NULL COMMENT '目标面试或冲刺截止日期',
    daily_question_goal INT NOT NULL DEFAULT 5 COMMENT '每日计划刷题数量，1到100',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
        ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_study_goal_user (user_id),
    CONSTRAINT fk_user_study_goal_user
        FOREIGN KEY (user_id) REFERENCES users (id)
        ON DELETE CASCADE ON UPDATE RESTRICT,
    CONSTRAINT chk_user_study_goal_daily
        CHECK (daily_question_goal BETWEEN 1 AND 100)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '用户求职冲刺目标配置表';

CREATE TABLE IF NOT EXISTS user_question_practice (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    user_id BIGINT NOT NULL COMMENT '所属用户ID',
    question_id BIGINT NOT NULL COMMENT '关联题目ID',
    favorited TINYINT NOT NULL DEFAULT 0 COMMENT '是否收藏：0否，1是',
    mistake TINYINT NOT NULL DEFAULT 0 COMMENT '是否在错题本：0否，1是',
    mastery VARCHAR(16) NOT NULL DEFAULT 'UNSEEN' COMMENT '掌握度：UNSEEN/MASTERED/FUZZY/REVIEW',
    note_content LONGTEXT NULL COMMENT '用户个人刷题Markdown笔记',
    last_practiced_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '最近练习互动时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
        ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_question_practice (user_id, question_id),
    KEY idx_uqp_user_favorited (user_id, favorited, updated_at),
    KEY idx_uqp_user_mistake (user_id, mistake, updated_at),
    KEY idx_uqp_user_mastery (user_id, mastery),
    CONSTRAINT fk_uqp_user
        FOREIGN KEY (user_id) REFERENCES users (id)
        ON DELETE CASCADE ON UPDATE RESTRICT,
    CONSTRAINT fk_uqp_question
        FOREIGN KEY (question_id) REFERENCES question (id)
        ON DELETE CASCADE ON UPDATE RESTRICT,
    CONSTRAINT chk_uqp_favorited CHECK (favorited IN (0, 1)),
    CONSTRAINT chk_uqp_mistake CHECK (mistake IN (0, 1)),
    CONSTRAINT chk_uqp_mastery
        CHECK (mastery IN ('UNSEEN', 'MASTERED', 'FUZZY', 'REVIEW'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '用户题目练习状态、收藏错题与个人笔记表';

ALTER TABLE interview_session
    ADD COLUMN interviewer_style VARCHAR(24) NOT NULL DEFAULT 'GENTLE'
        COMMENT '面试官风格：GENTLE温和引导 / STRICT严苛追问 / ARCHITECT架构深挖'
        AFTER selected_bank_ids_json,
    ADD COLUMN target_question_count INT NULL
        COMMENT '用户期望目标总题数（4到15），为空则使用默认8/5/2上限'
        AFTER interviewer_style;

ALTER TABLE interview_session
    ADD CONSTRAINT chk_interview_session_style
        CHECK (interviewer_style IN ('GENTLE', 'STRICT', 'ARCHITECT')),
    ADD CONSTRAINT chk_interview_session_target_count
        CHECK (target_question_count IS NULL OR (target_question_count BETWEEN 4 AND 15));

ALTER TABLE interview_report
    ADD COLUMN completed_topics_json JSON NULL
        COMMENT '候选人已勾选完成的复习计划主题键数组，JSON格式'
        AFTER review_plan_json;
