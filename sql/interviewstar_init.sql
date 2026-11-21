-- InterviewStar MySQL 8 初始化脚本。
-- 可重复执行：只创建缺失结构，不删除已有数据。

SET NAMES utf8mb4;
SET time_zone = '+08:00';

CREATE DATABASE IF NOT EXISTS interviewstar
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_0900_ai_ci;

USE interviewstar;

CREATE TABLE IF NOT EXISTS users (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    username VARCHAR(50) NOT NULL COMMENT '登录账号',
    password_hash VARCHAR(100) NOT NULL COMMENT 'BCrypt密码哈希',
    nickname VARCHAR(128) NULL COMMENT '显示名称',
    avatar_url VARCHAR(2048) NULL COMMENT '头像地址',
    profile VARCHAR(1024) NULL COMMENT '用户简介',
    role VARCHAR(16) NOT NULL DEFAULT 'USER' COMMENT '角色：用户 / 管理员 / 封禁',
    status VARCHAR(16) NOT NULL DEFAULT 'ENABLED' COMMENT '状态：启用 / 禁用',
    phone_number VARCHAR(32) NULL COMMENT '手机号',
    email VARCHAR(128) NULL COMMENT '邮箱',
    grade VARCHAR(64) NULL COMMENT '年级',
    work_experience VARCHAR(256) NULL COMMENT '工作经验',
    expertise_direction VARCHAR(256) NULL COMMENT '擅长方向',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
        ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0未删除，1已删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_users_username (username),
    KEY idx_users_role_status (role, status),
    CONSTRAINT chk_users_role CHECK (role IN ('USER', 'ADMIN', 'BAN')),
    CONSTRAINT chk_users_status CHECK (status IN ('ENABLED', 'DISABLED'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '平台用户表';

CREATE TABLE IF NOT EXISTS question_bank (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    title VARCHAR(128) NOT NULL COMMENT '题库标题',
    description TEXT NULL COMMENT '题库描述',
    picture VARCHAR(2048) NULL COMMENT '题库封面地址',
    owner_type VARCHAR(16) NOT NULL COMMENT '归属类型：官方 / 用户',
    owner_id BIGINT NULL COMMENT '归属用户ID，官方题库为空',
    visibility VARCHAR(16) NOT NULL COMMENT '可见范围：公开 / 私有',
    status VARCHAR(16) NOT NULL DEFAULT 'DRAFT' COMMENT '状态：草稿 / 就绪 / 禁用',
    created_by BIGINT NULL COMMENT '创建人用户ID',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
        ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0未删除，1已删除',
    PRIMARY KEY (id),
    KEY idx_question_bank_owner (owner_type, owner_id),
    KEY idx_question_bank_visibility_status (visibility, status),
    KEY idx_question_bank_created_by (created_by),
    CONSTRAINT fk_question_bank_owner
        FOREIGN KEY (owner_id) REFERENCES users (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_question_bank_created_by
        FOREIGN KEY (created_by) REFERENCES users (id)
        ON DELETE SET NULL ON UPDATE RESTRICT,
    CONSTRAINT chk_question_bank_owner
        CHECK (
            (owner_type = 'SYSTEM' AND owner_id IS NULL)
            OR (owner_type = 'USER' AND owner_id IS NOT NULL)
        ),
    CONSTRAINT chk_question_bank_visibility
        CHECK (visibility IN ('PUBLIC', 'PRIVATE')),
    CONSTRAINT chk_question_bank_system_visibility
        CHECK (owner_type <> 'SYSTEM' OR visibility = 'PUBLIC'),
    CONSTRAINT chk_question_bank_status
        CHECK (status IN ('DRAFT', 'READY', 'DISABLED'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '官方题库和个人题库表';

CREATE TABLE IF NOT EXISTS question_import_task (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    question_bank_id BIGINT NOT NULL COMMENT '目标题库ID',
    user_id BIGINT NOT NULL COMMENT '所属用户ID',
    original_filename VARCHAR(512) NOT NULL COMMENT '原始上传文件名',
    stored_file_key VARCHAR(1024) NOT NULL COMMENT '对象存储文件键',
    file_hash CHAR(64) NOT NULL COMMENT '原始文件字节的SHA-256哈希',
    idempotency_key VARCHAR(128) NOT NULL COMMENT '客户端幂等键',
    status VARCHAR(24) NOT NULL DEFAULT 'PENDING' COMMENT '导入任务状态',
    total_count INT NOT NULL DEFAULT 0 COMMENT '解析题目总数',
    success_count INT NOT NULL DEFAULT 0 COMMENT '成功入库题目数',
    failed_count INT NOT NULL DEFAULT 0 COMMENT '失败题目数',
    error_summary TEXT NULL COMMENT '失败摘要',
    warnings_json JSON NULL COMMENT '非致命解析警告，JSON格式',
    model_name VARCHAR(64) NULL COMMENT '解析所用大模型名称',
    prompt_version VARCHAR(64) NULL COMMENT '解析所用提示词版本',
    llm_call_count INT NOT NULL DEFAULT 0 COMMENT '本次导入的大模型调用次数',
    retention_expires_at DATETIME(3) NULL COMMENT '原始文件保留到期时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    started_at DATETIME(3) NULL COMMENT '开始处理时间',
    finished_at DATETIME(3) NULL COMMENT '完成处理时间',
    deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0未删除，1已删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_import_task_user_idempotency (user_id, idempotency_key),
    KEY idx_import_task_bank_status (question_bank_id, status),
    KEY idx_import_task_user_file_hash (user_id, file_hash),
    KEY idx_import_task_retention (retention_expires_at, deleted),
    CONSTRAINT fk_import_task_bank
        FOREIGN KEY (question_bank_id) REFERENCES question_bank (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_import_task_user
        FOREIGN KEY (user_id) REFERENCES users (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_import_task_status
        CHECK (
            status IN (
                'PENDING',
                'EXTRACTING',
                'PARSING',
                'PERSISTING',
                'INDEXING',
                'SUCCESS',
                'PARTIAL_SUCCESS',
                'FAILED'
            )
        )
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '题库导入任务表';

CREATE TABLE IF NOT EXISTS question (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    title VARCHAR(256) NOT NULL COMMENT '题目标题',
    content LONGTEXT NOT NULL COMMENT '题目内容，支持Markdown或纯文本',
    answer LONGTEXT NULL COMMENT '参考答案，原文没有答案时为空',
    tags_json JSON NULL COMMENT '题目标签，JSON数组',
    skills_json JSON NULL COMMENT '考察技能，JSON数组',
    question_type VARCHAR(24) NOT NULL COMMENT '题型',
    difficulty VARCHAR(16) NOT NULL COMMENT '难度',
    owner_type VARCHAR(16) NOT NULL COMMENT '归属类型：官方 / 用户',
    owner_id BIGINT NULL COMMENT '归属用户ID，官方题目为空',
    content_hash CHAR(64) NOT NULL COMMENT '题目内容SHA-256指纹',
    source_type VARCHAR(16) NOT NULL COMMENT '来源：后台录入 / 文件导入 / 旧数据迁移',
    import_task_id BIGINT NULL COMMENT '来源导入任务ID',
    legacy_question_id BIGINT NULL COMMENT '旧系统中的原始题目ID',
    created_by BIGINT NULL COMMENT '创建人用户ID',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
        ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0未删除，1已删除',
    PRIMARY KEY (id),
    KEY idx_question_owner (owner_type, owner_id),
    KEY idx_question_type_difficulty (question_type, difficulty),
    KEY idx_question_import_task (import_task_id),
    KEY idx_question_content_hash (content_hash),
    CONSTRAINT fk_question_owner
        FOREIGN KEY (owner_id) REFERENCES users (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_question_import_task
        FOREIGN KEY (import_task_id) REFERENCES question_import_task (id)
        ON DELETE SET NULL ON UPDATE RESTRICT,
    CONSTRAINT fk_question_created_by
        FOREIGN KEY (created_by) REFERENCES users (id)
        ON DELETE SET NULL ON UPDATE RESTRICT,
    CONSTRAINT chk_question_owner
        CHECK (
            (owner_type = 'SYSTEM' AND owner_id IS NULL)
            OR (owner_type = 'USER' AND owner_id IS NOT NULL)
        ),
    CONSTRAINT chk_question_type
        CHECK (question_type IN ('BASIC', 'EXPERIENCE', 'DESIGN', 'ALGORITHM')),
    CONSTRAINT chk_question_difficulty
        CHECK (difficulty IN ('EASY', 'MEDIUM', 'HARD')),
    CONSTRAINT chk_question_source
        CHECK (source_type IN ('ADMIN', 'IMPORT', 'LEGACY'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '结构化面试题目表';

CREATE TABLE IF NOT EXISTS question_bank_question (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    question_bank_id BIGINT NOT NULL COMMENT '题库ID',
    question_id BIGINT NOT NULL COMMENT '题目ID',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_bank_question (question_bank_id, question_id),
    KEY idx_bank_question_question (question_id),
    CONSTRAINT fk_bank_question_bank
        FOREIGN KEY (question_bank_id) REFERENCES question_bank (id)
        ON DELETE CASCADE ON UPDATE RESTRICT,
    CONSTRAINT fk_bank_question_question
        FOREIGN KEY (question_id) REFERENCES question (id)
        ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '题库与题目关联关系表';

CREATE TABLE IF NOT EXISTS question_index_outbox (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    question_id BIGINT NOT NULL COMMENT '题目ID',
    event_type VARCHAR(16) NOT NULL COMMENT '事件类型：新增更新 / 删除',
    content_hash CHAR(64) NULL COMMENT '当前索引事件对应的内容哈希',
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '索引任务状态',
    retry_count INT NOT NULL DEFAULT 0 COMMENT '已重试次数',
    next_retry_at DATETIME(3) NULL COMMENT '下次重试时间',
    last_error VARCHAR(2048) NULL COMMENT '最近一次处理错误',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
        ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_index_outbox_question (question_id),
    KEY idx_index_outbox_dispatch (status, next_retry_at, created_at),
    CONSTRAINT fk_index_outbox_question
        FOREIGN KEY (question_id) REFERENCES question (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_index_outbox_event
        CHECK (event_type IN ('UPSERT', 'DELETE')),
    CONSTRAINT chk_index_outbox_status
        CHECK (status IN ('PENDING', 'PROCESSING', 'DONE', 'FAILED'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = 'RAG索引事务消息表';

CREATE TABLE IF NOT EXISTS interview_session (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    user_id BIGINT NOT NULL COMMENT '候选人用户ID',
    jd_text LONGTEXT NOT NULL COMMENT '原始岗位JD文本',
    resume_text LONGTEXT NOT NULL COMMENT '原始简历文本',
    position VARCHAR(256) NULL COMMENT '识别出的目标岗位',
    status VARCHAR(24) NOT NULL DEFAULT 'INIT' COMMENT '面试会话状态',
    selected_bank_ids_json JSON NULL COMMENT '使用的题库ID列表',
    candidate_profile TEXT NULL COMMENT '最新候选人画像摘要',
    error_code VARCHAR(64) NULL COMMENT '标准化错误码',
    model_name VARCHAR(64) NULL COMMENT '面试所用大模型名称',
    prompt_version VARCHAR(64) NULL COMMENT '面试所用提示词版本',
    retention_expires_at DATETIME(3) NULL COMMENT '敏感文本保留到期时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    started_at DATETIME(3) NULL COMMENT '面试开始时间',
    finished_at DATETIME(3) NULL COMMENT '面试结束或终止时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
        ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0未删除，1已删除',
    PRIMARY KEY (id),
    KEY idx_interview_session_user_created (user_id, created_at),
    KEY idx_interview_session_status (status),
    KEY idx_interview_session_retention (retention_expires_at, deleted),
    CONSTRAINT fk_interview_session_user
        FOREIGN KEY (user_id) REFERENCES users (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_interview_session_status
        CHECK (
            status IN (
                'INIT',
                'PLANNING',
                'INTERVIEWING',
                'EVALUATING',
                'COMPLETED',
                'TERMINATED',
                'INTERRUPTED',
                'FAILED'
            )
        )
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = 'AI模拟面试会话表';

CREATE TABLE IF NOT EXISTS interview_question (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    interview_id BIGINT NOT NULL COMMENT '面试会话ID',
    question_no INT NOT NULL COMMENT '面试中的题目序号，从1开始',
    source_question_id BIGINT NULL COMMENT '来源题目ID，LLM出题时为空',
    source_type VARCHAR(16) NOT NULL COMMENT '来源类型：题库 / 大模型',
    question_snapshot LONGTEXT NOT NULL COMMENT '展示时冻结的题目快照',
    reference_snapshot LONGTEXT NULL COMMENT '展示时冻结的参考答案快照',
    type VARCHAR(24) NOT NULL COMMENT '题型',
    difficulty VARCHAR(16) NOT NULL COMMENT '难度',
    skills_json JSON NULL COMMENT '本题考察的技能，JSON数组',
    user_answer LONGTEXT NULL COMMENT '候选人回答',
    score DECIMAL(5, 2) NULL COMMENT '回答得分，0到100',
    score_status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '评分状态：待评分 / 已评分 / 评分失败',
    feedback TEXT NULL COMMENT '单题反馈',
    key_points_hit_json JSON NULL COMMENT '回答命中的参考要点，JSON数组',
    key_points_missed_json JSON NULL COMMENT '回答遗漏的参考要点，JSON数组',
    follow_up_question LONGTEXT NULL COMMENT '生成的追问问题',
    follow_up_answer LONGTEXT NULL COMMENT '候选人的追问回答',
    follow_up_score DECIMAL(5, 2) NULL COMMENT '追问回答得分',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '快照创建时间',
    answered_at DATETIME(3) NULL COMMENT '主回答提交时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_interview_question_no (interview_id, question_no),
    KEY idx_interview_question_source (source_question_id),
    CONSTRAINT fk_interview_question_session
        FOREIGN KEY (interview_id) REFERENCES interview_session (id)
        ON DELETE CASCADE ON UPDATE RESTRICT,
    CONSTRAINT fk_interview_question_source
        FOREIGN KEY (source_question_id) REFERENCES question (id)
        ON DELETE SET NULL ON UPDATE RESTRICT,
    CONSTRAINT chk_interview_question_source
        CHECK (source_type IN ('BANK', 'LLM')),
    CONSTRAINT chk_interview_question_type
        CHECK (type IN ('BASIC', 'EXPERIENCE', 'DESIGN', 'ALGORITHM')),
    CONSTRAINT chk_interview_question_difficulty
        CHECK (difficulty IN ('EASY', 'MEDIUM', 'HARD')),
    CONSTRAINT chk_interview_question_score
        CHECK (score IS NULL OR (score >= 0 AND score <= 100)),
    CONSTRAINT chk_interview_question_score_status
        CHECK (score_status IN ('PENDING', 'SCORED', 'FAILED')),
    CONSTRAINT chk_interview_follow_up_score
        CHECK (follow_up_score IS NULL OR (follow_up_score >= 0 AND follow_up_score <= 100))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '面试题目快照与回答表';

CREATE TABLE IF NOT EXISTS interview_report (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    interview_id BIGINT NOT NULL COMMENT '面试会话ID',
    overall_score DECIMAL(5, 2) NOT NULL DEFAULT 0 COMMENT '综合得分，0到100',
    overall_level VARCHAR(2) NULL COMMENT '综合等级A/B/C/D',
    dimension_score_json JSON NULL COMMENT '能力维度得分，JSON格式',
    strengths_json JSON NULL COMMENT '候选人优势，JSON数组',
    weaknesses_json JSON NULL COMMENT '候选人短板，JSON数组',
    report_json JSON NULL COMMENT '完整评估报告，JSON格式',
    review_plan_json JSON NULL COMMENT '个性化复习计划，JSON格式',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
        ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0未删除，1已删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_interview_report_interview (interview_id),
    CONSTRAINT fk_interview_report_session
        FOREIGN KEY (interview_id) REFERENCES interview_session (id)
        ON DELETE CASCADE ON UPDATE RESTRICT,
    CONSTRAINT chk_interview_report_score
        CHECK (overall_score >= 0 AND overall_score <= 100),
    CONSTRAINT chk_interview_report_level
        CHECK (overall_level IS NULL OR overall_level IN ('A', 'B', 'C', 'D'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = 'AI面试评估与复习计划表';

CREATE TABLE IF NOT EXISTS user_weak_point (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    user_id BIGINT NOT NULL COMMENT '候选人用户ID',
    topic VARCHAR(512) NOT NULL COMMENT '薄弱知识点',
    latest_score DECIMAL(5, 2) NOT NULL COMMENT '该知识点最近一次得分',
    hit_count INT NOT NULL DEFAULT 1 COMMENT '该知识点考察次数',
    wrong_count INT NOT NULL DEFAULT 0 COMMENT '该知识点低分次数',
    last_seen DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '最近考察时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
        ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0未删除，1已删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_weak_point_topic (user_id, topic),
    KEY idx_user_weak_point_last_seen (user_id, last_seen),
    CONSTRAINT fk_user_weak_point_user
        FOREIGN KEY (user_id) REFERENCES users (id)
        ON DELETE CASCADE ON UPDATE RESTRICT,
    CONSTRAINT chk_user_weak_point_score
        CHECK (latest_score >= 0 AND latest_score <= 100),
    CONSTRAINT chk_user_weak_point_counts
        CHECK (hit_count >= 0 AND wrong_count >= 0)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '长期薄弱知识点表';
