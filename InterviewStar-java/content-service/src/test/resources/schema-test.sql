DROP TABLE IF EXISTS user_question_practice;
DROP TABLE IF EXISTS question_index_outbox;
DROP TABLE IF EXISTS question_import_task;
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
    deleted TINYINT NOT NULL DEFAULT 0,
    UNIQUE (username)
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
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE (question_bank_id, question_id)
);

CREATE TABLE question_import_task (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    question_bank_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    original_filename VARCHAR(255) NOT NULL,
    stored_file_key VARCHAR(512) NOT NULL,
    file_hash VARCHAR(64) NOT NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    status VARCHAR(24) NOT NULL,
    total_count INT NOT NULL DEFAULT 0,
    success_count INT NOT NULL DEFAULT 0,
    failed_count INT NOT NULL DEFAULT 0,
    error_summary TEXT NULL,
    warnings_json TEXT NULL,
    model_name VARCHAR(64) NULL,
    prompt_version VARCHAR(64) NULL,
    llm_call_count INT NOT NULL DEFAULT 0,
    retention_expires_at TIMESTAMP(3) NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    started_at TIMESTAMP(3) NULL,
    finished_at TIMESTAMP(3) NULL,
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    deleted TINYINT NOT NULL DEFAULT 0,
    UNIQUE (user_id, idempotency_key)
);

CREATE TABLE question_index_outbox (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    question_id BIGINT NOT NULL,
    event_type VARCHAR(16) NOT NULL,
    content_hash VARCHAR(64) NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    retry_count INT NOT NULL DEFAULT 0,
    next_retry_at TIMESTAMP(3) NULL,
    last_error TEXT NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    processed_at TIMESTAMP(3) NULL
);

CREATE TABLE user_question_practice (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    favorited TINYINT NOT NULL DEFAULT 0,
    mistake TINYINT NOT NULL DEFAULT 0,
    mastery VARCHAR(16) NOT NULL DEFAULT 'UNSEEN',
    note_content TEXT NULL,
    last_practiced_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE (user_id, question_id)
);
