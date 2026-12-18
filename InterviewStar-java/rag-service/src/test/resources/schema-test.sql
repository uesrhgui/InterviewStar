DROP TABLE IF EXISTS question_index_outbox;
DROP TABLE IF EXISTS question_bank_question;
DROP TABLE IF EXISTS question;
DROP TABLE IF EXISTS question_bank;
DROP TABLE IF EXISTS users;

CREATE TABLE users (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    role VARCHAR(16) NOT NULL DEFAULT 'USER',
    member_expire_at TIMESTAMP(3) NULL,
    deleted TINYINT NOT NULL DEFAULT 0
);

CREATE TABLE question_bank (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    owner_type VARCHAR(16) NOT NULL,
    owner_id BIGINT NULL,
    visibility VARCHAR(16) NOT NULL,
    status VARCHAR(16) NOT NULL,
    member_only TINYINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP(3) DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) DEFAULT CURRENT_TIMESTAMP(3),
    deleted TINYINT NOT NULL DEFAULT 0
);

CREATE TABLE question (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    title VARCHAR(256) NOT NULL,
    content CLOB NOT NULL,
    answer CLOB NULL,
    tags_json CLOB NULL,
    skills_json CLOB NULL,
    question_type VARCHAR(24) NOT NULL,
    difficulty VARCHAR(16) NOT NULL,
    member_only TINYINT NOT NULL DEFAULT 0,
    owner_type VARCHAR(16) NOT NULL,
    owner_id BIGINT NULL,
    content_hash VARCHAR(64) NOT NULL,
    created_at TIMESTAMP(3) DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) DEFAULT CURRENT_TIMESTAMP(3),
    deleted TINYINT NOT NULL DEFAULT 0
);

CREATE TABLE question_bank_question (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    question_bank_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    created_at TIMESTAMP(3) DEFAULT CURRENT_TIMESTAMP(3)
);

CREATE TABLE question_index_outbox (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    question_id BIGINT NOT NULL,
    event_type VARCHAR(16) NOT NULL,
    content_hash VARCHAR(64) NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    retry_count INT NOT NULL DEFAULT 0,
    next_retry_at TIMESTAMP(3) NULL,
    last_error VARCHAR(2048) NULL,
    created_at TIMESTAMP(3) DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) DEFAULT CURRENT_TIMESTAMP(3)
);
