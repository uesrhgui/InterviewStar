DROP TABLE IF EXISTS interview_quota_usage;
DROP TABLE IF EXISTS user_weak_point;
DROP TABLE IF EXISTS interview_report;
DROP TABLE IF EXISTS interview_question;
DROP TABLE IF EXISTS interview_session;
DROP TABLE IF EXISTS question_bank_question;
DROP TABLE IF EXISTS question;
DROP TABLE IF EXISTS question_bank;
DROP TABLE IF EXISTS users;

CREATE TABLE users (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(64) NOT NULL,
    password_hash VARCHAR(255) NULL,
    nickname VARCHAR(64) NULL,
    avatar_url VARCHAR(512) NULL,
    profile VARCHAR(512) NULL,
    role VARCHAR(16) NOT NULL DEFAULT 'USER',
    status VARCHAR(16) NOT NULL DEFAULT 'ENABLED',
    phone_number VARCHAR(32) NULL,
    email VARCHAR(128) NULL,
    grade VARCHAR(32) NULL,
    work_experience VARCHAR(128) NULL,
    expertise_direction VARCHAR(128) NULL,
    member_expire_at TIMESTAMP(3) NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    deleted TINYINT NOT NULL DEFAULT 0
);

CREATE TABLE question_bank (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    title VARCHAR(256) NOT NULL,
    description TEXT NULL,
    picture VARCHAR(512) NULL,
    owner_type VARCHAR(16) NOT NULL,
    owner_id BIGINT NULL,
    visibility VARCHAR(16) NOT NULL,
    status VARCHAR(16) NOT NULL,
    member_only TINYINT NOT NULL DEFAULT 0,
    created_by BIGINT NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    deleted TINYINT NOT NULL DEFAULT 0
);

CREATE TABLE question (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    title VARCHAR(256) NULL,
    content TEXT NOT NULL,
    answer TEXT NULL,
    tags_json TEXT NULL,
    skills_json TEXT NULL,
    question_type VARCHAR(32) NULL,
    difficulty VARCHAR(16) NULL,
    member_only TINYINT NOT NULL DEFAULT 0,
    owner_type VARCHAR(16) NOT NULL,
    owner_id BIGINT NULL,
    content_hash VARCHAR(64) NULL,
    source_type VARCHAR(24) NULL,
    import_task_id BIGINT NULL,
    legacy_question_id BIGINT NULL,
    created_by BIGINT NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    deleted TINYINT NOT NULL DEFAULT 0
);

CREATE TABLE question_bank_question (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    question_bank_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
);

CREATE TABLE interview_session (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    jd_text TEXT NOT NULL,
    resume_text TEXT NOT NULL,
    position VARCHAR(256) NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'INIT',
    selected_bank_ids_json TEXT NULL,
    candidate_profile TEXT NULL,
    error_code VARCHAR(64) NULL,
    model_name VARCHAR(64) NULL,
    prompt_version VARCHAR(64) NULL,
    retention_expires_at TIMESTAMP(3) NULL,
    started_at TIMESTAMP(3) NULL,
    finished_at TIMESTAMP(3) NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    deleted TINYINT NOT NULL DEFAULT 0
);

CREATE TABLE interview_question (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    interview_id BIGINT NOT NULL,
    question_no INT NOT NULL,
    source_question_id BIGINT NULL,
    source_type VARCHAR(16) NOT NULL,
    question_snapshot TEXT NOT NULL,
    reference_snapshot TEXT NULL,
    type VARCHAR(24) NOT NULL,
    difficulty VARCHAR(16) NOT NULL,
    skills_json TEXT NULL,
    user_answer TEXT NULL,
    score DECIMAL(5, 2) NULL,
    score_status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    feedback TEXT NULL,
    key_points_hit_json TEXT NULL,
    key_points_missed_json TEXT NULL,
    follow_up_question TEXT NULL,
    follow_up_answer TEXT NULL,
    follow_up_score DECIMAL(5, 2) NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    answered_at TIMESTAMP(3) NULL
);

CREATE TABLE interview_report (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    interview_id BIGINT NOT NULL,
    overall_score DECIMAL(5, 2) NOT NULL DEFAULT 0,
    overall_level VARCHAR(2) NULL,
    dimension_score_json TEXT NULL,
    strengths_json TEXT NULL,
    weaknesses_json TEXT NULL,
    report_json TEXT NULL,
    review_plan_json TEXT NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    deleted TINYINT NOT NULL DEFAULT 0
);

CREATE TABLE user_weak_point (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    topic VARCHAR(512) NOT NULL,
    latest_score DECIMAL(5, 2) NOT NULL,
    hit_count INT NOT NULL DEFAULT 1,
    wrong_count INT NOT NULL DEFAULT 0,
    last_seen TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    deleted TINYINT NOT NULL DEFAULT 0
);

CREATE TABLE interview_quota_usage (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    usage_month DATE NOT NULL,
    used_count INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE (user_id, usage_month)
);
