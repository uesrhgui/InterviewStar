DROP TABLE IF EXISTS user_study_goal;
DROP TABLE IF EXISTS interview_quota_reservation;
DROP TABLE IF EXISTS membership_renewal_log;
DROP TABLE IF EXISTS interview_quota_usage;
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

CREATE TABLE interview_quota_usage (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    usage_month DATE NOT NULL,
    used_count INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE (user_id, usage_month)
);

CREATE TABLE membership_renewal_log (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    idempotency_key VARCHAR(128) NOT NULL,
    user_id BIGINT NOT NULL,
    source VARCHAR(32) NOT NULL,
    duration_days INT NOT NULL,
    previous_expire_at TIMESTAMP(3) NULL,
    new_expire_at TIMESTAMP(3) NOT NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE (idempotency_key),
    FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE TABLE interview_quota_reservation (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    reservation_key VARCHAR(128) NOT NULL,
    user_id BIGINT NOT NULL,
    usage_month DATE NOT NULL,
    status VARCHAR(16) NOT NULL,
    counted TINYINT NOT NULL DEFAULT 1,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE (reservation_key),
    FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE TABLE user_study_goal (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    target_role VARCHAR(128) NOT NULL,
    target_date DATE NULL,
    daily_question_goal INT NOT NULL DEFAULT 5,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE (user_id),
    FOREIGN KEY (user_id) REFERENCES users (id)
);
