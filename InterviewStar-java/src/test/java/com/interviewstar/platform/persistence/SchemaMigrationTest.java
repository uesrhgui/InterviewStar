package com.interviewstar.platform.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * 基于 MySQL Testcontainers 验证 Flyway 迁移脚本与数据库表结构约束。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Testcontainers
class SchemaMigrationTest {

    private static final List<String> EXPECTED_TABLES = List.of(
            "users",
            "question_bank",
            "question_import_task",
            "question",
            "question_bank_question",
            "question_index_outbox",
            "interview_session",
            "interview_question",
            "interview_report",
            "user_weak_point",
            "membership_order",
            "interview_quota_usage",
            "admin_operation_log",
            "membership_renewal_log",
            "interview_quota_reservation",
            "user_study_goal",
            "user_question_practice"
    );

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("interviewstar")
            .withUsername("test")
            .withPassword("test");

    /**
     * 在每个测试执行前运行数据库迁移，确保容器内的 schema 已就绪。
     */
    @BeforeEach
    void migrateBeforeEachTest() {
        flyway().migrate();
    }

    /**
     * 验证迁移创建全部预期表与唯一索引，且重复执行后校验仍能通过。
     *
     * @throws Exception 数据库连接或查询异常
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Test
    void migrationCreatesSchemaAndIsIdempotent() throws Exception {
        Flyway flyway = flyway();
        flyway.migrate();
        flyway.validate();

        try (Connection connection = openConnection()) {
            for (String table : EXPECTED_TABLES) {
                assertTrue(tableExists(connection, table), "Missing table: " + table);
            }
            assertEquals(5, countRows(connection, "flyway_schema_history"));
            assertEquals(1, countIndex(connection, "question_import_task",
                    "uk_import_task_user_idempotency"));
            assertEquals(1, countIndex(connection, "question_bank_question",
                    "uk_bank_question"));
            assertEquals(1, countIndex(connection, "interview_quota_usage",
                    "uk_interview_quota_user_month"));
            assertEquals(1, countIndex(connection, "membership_order",
                    "uk_membership_order_no"));
            assertEquals(1, countIndex(connection, "admin_operation_log",
                    "idx_admin_operation_created"));
            assertEquals(1, countIndex(connection, "membership_renewal_log",
                    "uk_membership_renewal_idempotency"));
            assertEquals(1, countIndex(connection, "interview_quota_reservation",
                    "uk_interview_quota_reservation_key"));
            assertEquals(1, countIndex(connection, "user_study_goal",
                    "uk_user_study_goal_user"));
            assertEquals(1, countIndex(connection, "user_question_practice",
                    "uk_user_question_practice"));
            assertTrue(columnExists(connection, "interview_session", "interviewer_style"));
            assertTrue(columnExists(connection, "interview_session", "target_question_count"));
            assertTrue(columnExists(connection, "interview_report", "completed_topics_json"));
        }
    }

    /**
     * 验证数据库约束会拒绝非法角色值、越界冲刺目标、非法练习状态以及非法面试配置记录。
     *
     * @throws Exception 数据库连接或更新异常
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Test
    void databaseConstraintsRejectInvalidData() throws Exception {
        try (Connection connection = openConnection();
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    INSERT INTO users (username, password_hash, role, status)
                    VALUES ('valid-user', 'bcrypt-hash', 'USER', 'ENABLED')
                    """);

            assertThrows(SQLException.class, () -> statement.executeUpdate("""
                    INSERT INTO users (username, password_hash, role, status)
                    VALUES ('invalid-role', 'bcrypt-hash', 'ROOT', 'ENABLED')
                    """));

            assertThrows(SQLException.class, () -> statement.executeUpdate("""
                    INSERT INTO question_bank
                        (title, owner_type, owner_id, visibility, status)
                    VALUES
                        ('invalid-system-bank', 'SYSTEM', 1, 'PUBLIC', 'READY')
                    """));

            assertThrows(SQLException.class, () -> statement.executeUpdate("""
                    INSERT INTO question_bank
                        (title, owner_type, owner_id, visibility, status, member_only)
                    VALUES
                        ('invalid-member-bank', 'USER', 1, 'PRIVATE', 'READY', 1)
                    """));

            assertThrows(SQLException.class, () -> statement.executeUpdate("""
                    INSERT INTO membership_order
                        (order_no, user_id, plan_code, plan_name, amount_fen, duration_days)
                    VALUES
                        ('invalid-order', 1, 'monthly', '月度会员', -1, 30)
                    """));

            assertThrows(SQLException.class, () -> statement.executeUpdate("""
                    INSERT INTO membership_renewal_log
                        (idempotency_key, user_id, source, duration_days, new_expire_at)
                    VALUES
                        ('invalid-renewal', 1, 'MOCK', 0, CURRENT_TIMESTAMP(3))
                    """));

            assertThrows(SQLException.class, () -> statement.executeUpdate("""
                    INSERT INTO interview_quota_reservation
                        (reservation_key, user_id, usage_month, status, counted)
                    VALUES
                        ('invalid-reservation', 1, '2026-12-01', 'UNKNOWN', 1)
                    """));

            statement.executeUpdate("""
                    INSERT INTO question
                        (title, content, question_type, difficulty, owner_type, content_hash, source_type)
                    VALUES
                        ('valid-q', 'content', 'BASIC', 'MEDIUM', 'SYSTEM',
                         'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa', 'ADMIN')
                    """);

            assertThrows(SQLException.class, () -> statement.executeUpdate("""
                    INSERT INTO user_study_goal
                        (user_id, target_role, daily_question_goal)
                    VALUES
                        (1, 'Java后端', 0)
                    """));

            assertThrows(SQLException.class, () -> statement.executeUpdate("""
                    INSERT INTO user_question_practice
                        (user_id, question_id, favorited, mistake, mastery)
                    VALUES
                        (1, 1, 0, 0, 'INVALID_MASTERY')
                    """));

            assertThrows(SQLException.class, () -> statement.executeUpdate("""
                    INSERT INTO interview_session
                        (user_id, jd_text, resume_text, interviewer_style)
                    VALUES
                        (1, 'jd', 'resume', 'INVALID_STYLE')
                    """));

            assertThrows(SQLException.class, () -> statement.executeUpdate("""
                    INSERT INTO interview_session
                        (user_id, jd_text, resume_text, interviewer_style, target_question_count)
                    VALUES
                        (1, 'jd', 'resume', 'STRICT', 20)
                    """));
        }
    }

    /**
     * 建立到 Testcontainers MySQL 的 JDBC 连接。
     *
     * @return 新打开的数据库连接
     */
    private Connection openConnection() throws SQLException {
        return DriverManager.getConnection(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
    }

    /**
     * 构建指向 Testcontainers MySQL 并加载 classpath:db/migration 的 Flyway 实例。
     *
     * @return 配置完成的 Flyway 实例
     */
    private Flyway flyway() {
        return Flyway.configure()
                .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .locations("classpath:db/migration")
                .load();
    }

    /**
     * 通过 information_schema 判断指定表是否存在。
     *
     * @param connection 数据库连接
     * @param tableName 待检查的表名
     * @return 表存在时返回 true
     */
    private boolean tableExists(Connection connection, String tableName) throws SQLException {
        try (var statement = connection.prepareStatement("""
                SELECT COUNT(*)
                FROM information_schema.tables
                WHERE table_schema = DATABASE()
                  AND table_name = ?
                """)) {
            statement.setString(1, tableName);
            try (ResultSet resultSet = statement.executeQuery()) {
                resultSet.next();
                return resultSet.getInt(1) == 1;
            }
        }
    }

    /**
     * 通过 information_schema 判断指定表的列是否存在。
     *
     * @param connection 数据库连接
     * @param tableName 待检查的表名
     * @param columnName 待检查的列名
     * @return 列存在时返回 true
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private boolean columnExists(Connection connection, String tableName, String columnName)
            throws SQLException {
        try (var statement = connection.prepareStatement("""
                SELECT COUNT(*)
                FROM information_schema.columns
                WHERE table_schema = DATABASE()
                  AND table_name = ?
                  AND column_name = ?
                """)) {
            statement.setString(1, tableName);
            statement.setString(2, columnName);
            try (ResultSet resultSet = statement.executeQuery()) {
                resultSet.next();
                return resultSet.getInt(1) == 1;
            }
        }
    }

    /**
     * 统计指定表的行数。
     *
     * @param connection 数据库连接
     * @param tableName 待统计的表名
     * @return 表中的行数
     */
    private int countRows(Connection connection, String tableName) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("SELECT COUNT(*) FROM " + tableName)) {
            resultSet.next();
            return resultSet.getInt(1);
        }
    }

    /**
     * 统计指定表上指定索引对应的索引条目数量。
     *
     * @param connection 数据库连接
     * @param tableName 索引所属的表名
     * @param indexName 待检查的索引名
     * @return 索引条目数量
     */
    private int countIndex(Connection connection, String tableName, String indexName)
            throws SQLException {
        try (var statement = connection.prepareStatement("""
                SELECT COUNT(DISTINCT index_name)
                FROM information_schema.statistics
                WHERE table_schema = DATABASE()
                  AND table_name = ?
                  AND index_name = ?
                """)) {
            statement.setString(1, tableName);
            statement.setString(2, indexName);
            try (ResultSet resultSet = statement.executeQuery()) {
                resultSet.next();
                return resultSet.getInt(1);
            }
        }
    }
}
