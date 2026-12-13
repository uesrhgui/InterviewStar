-- InterviewStar 管理员操作日志迁移 V3。
-- 日志表不绑定用户外键，保留管理员账号快照，避免用户删除后丢失历史。

SET NAMES utf8mb4;
SET time_zone = '+08:00';

CREATE TABLE IF NOT EXISTS admin_operation_log (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    admin_id BIGINT NOT NULL COMMENT '操作管理员ID快照',
    admin_account VARCHAR(64) NOT NULL COMMENT '操作管理员账号快照',
    action VARCHAR(32) NOT NULL COMMENT '操作类型：CREATE/UPDATE/DELETE/IMPORT',
    resource_type VARCHAR(32) NOT NULL COMMENT '资源类型：USER/QUESTION_BANK/QUESTION等',
    resource_id VARCHAR(64) NULL COMMENT '资源ID快照',
    description VARCHAR(512) NOT NULL COMMENT '中文操作摘要',
    request_method VARCHAR(16) NOT NULL COMMENT 'HTTP方法',
    request_path VARCHAR(512) NOT NULL COMMENT '请求路径',
    result_status VARCHAR(16) NOT NULL COMMENT '结果：SUCCESS/FAILED',
    error_message VARCHAR(512) NULL COMMENT '失败摘要',
    duration_ms BIGINT NOT NULL DEFAULT 0 COMMENT '执行耗时毫秒',
    ip_address VARCHAR(64) NULL COMMENT '来源IP',
    user_agent VARCHAR(512) NULL COMMENT '客户端标识',
    trace_id VARCHAR(64) NULL COMMENT '链路追踪号',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '操作时间',
    PRIMARY KEY (id),
    KEY idx_admin_operation_created (created_at),
    KEY idx_admin_operation_admin_created (admin_id, created_at),
    KEY idx_admin_operation_action_created (action, created_at),
    KEY idx_admin_operation_resource (resource_type, resource_id),
    KEY idx_admin_operation_result_created (result_status, created_at),
    CONSTRAINT chk_admin_operation_result
        CHECK (result_status IN ('SUCCESS', 'FAILED')),
    CONSTRAINT chk_admin_operation_duration
        CHECK (duration_ms >= 0)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '管理员操作日志表';
