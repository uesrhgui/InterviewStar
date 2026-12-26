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
            "interview_quota_reservation"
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
            assertEquals(4, countRows(connection, "flyway_schema_history"));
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
        }
    }

    /**
     * 验证数据库约束会拒绝非法角色值以及缺少合法归属的系统题库记录。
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
