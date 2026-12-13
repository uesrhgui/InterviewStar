package com.interviewstar.platform.reports;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewstar.platform.mapper.reports.UserWeakPointMapper;
import com.interviewstar.platform.model.entity.reports.UserWeakPoint;
import java.lang.reflect.InvocationTargetException;
import java.time.LocalDateTime;
import java.util.List;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * 长期薄弱点服务测试，验证低分新增/累计、高分删除、30 天过滤和用户隔离。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Testcontainers
@SpringBootTest
@ActiveProfiles("test")
class WeakPointServiceTest {

    private static final String SERVICE = "com.interviewstar.platform.service.reports.WeakPointService";
    private static final String SECRET = "test-only-secret-with-at-least-32-characters";

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("interviewstar").withUsername("test").withPassword("test")
            .withCommand("mysqld --log-bin-trust-function-creators=1");

    /**
     * 注册测试数据库与 Redis。
     *
     * @param registry 动态属性
     */
    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.datasource.driver-class-name", MYSQL::getDriverClassName);
        registry.add("spring.flyway.enabled", () -> true);
        registry.add("spring.data.redis.host", () -> "localhost");
        registry.add("spring.data.redis.port", () -> 6379);
        registry.add("spring.data.redis.database", () -> 15);
        registry.add("platform.jwt.secret", () -> SECRET);
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private UserWeakPointMapper mapper;

    private Object service;
    private long userId;

    /**
     * 清理数据并创建真实服务。
     *
     * @throws Exception 反射创建失败时抛出
     */
    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate.update("DELETE FROM user_weak_point");
        jdbcTemplate.update("DELETE FROM membership_order");
        jdbcTemplate.update("DELETE FROM interview_quota_usage");
        jdbcTemplate.update("DELETE FROM users");
        jdbcTemplate.update("INSERT INTO users(username,password_hash,role,status) "
                + "VALUES ('weak_user','hash','USER','ENABLED')");
        userId = jdbcTemplate.queryForObject("SELECT MAX(id) FROM users", Long.class);
        try {
            service = Class.forName("com.interviewstar.platform.service.reports.impl.WeakPointServiceImpl")
                    .getConstructor(UserWeakPointMapper.class).newInstance(mapper);
        } catch (ClassNotFoundException exception) {
            Assertions.fail("缺少 WeakPointService 实现", exception);
        }
    }

    /**
     * 验证低于 60 分新增并累计，达到 80 分逻辑删除且不再出现在列表。
     *
     * @throws Exception 调用失败时抛出
     */
    @Test
    void recordsLowScoresAndRemovesTopicAtEighty() throws Exception {
        record("Java", 55);
        record("Java", 50);

        UserWeakPoint point = mapper.selectList(null).get(0);
        assertThat(point.getLatestScore()).isEqualByComparingTo("50");
        assertThat(point.getHitCount()).isEqualTo(2);
        assertThat(point.getWrongCount()).isEqualTo(2);

        record("Java", 85);
        assertThat(mapper.selectList(null)).isEmpty();
        assertThat(listMine()).isEmpty();
    }

    /**
     * 验证列表只返回当前用户 30 天内的薄弱点。
     *
     * @throws Exception 调用失败时抛出
     */
    @Test
    void listMineExcludesOtherUsersAndTopicsOlderThanThirtyDays() throws Exception {
        insertPoint(userId, "旧知识", LocalDateTime.now().minusDays(31));
        insertPoint(userId, "当前知识", LocalDateTime.now().minusDays(1));
        jdbcTemplate.update("INSERT INTO users(username,password_hash,role,status) "
                + "VALUES ('other_weak_user','hash','USER','ENABLED')");
        long other = jdbcTemplate.queryForObject("SELECT MAX(id) FROM users", Long.class);
        insertPoint(other, "他人知识", LocalDateTime.now());

        List<?> result = listMine();

        assertThat(result).hasSize(1);
        Object view = result.get(0);
        assertThat(view.getClass().getMethod("getTopic").invoke(view)).isEqualTo("当前知识");
    }

    /**
     * 调用 record 方法。
     *
     * @param topic 主题
     * @param score 分数
     * @throws Exception 调用失败时抛出
     */
    private void record(String topic, double score) throws Exception {
        try {
            service.getClass().getMethod("record", Long.class, String.class, double.class)
                    .invoke(service, userId, topic, score);
        } catch (InvocationTargetException exception) {
            if (exception.getCause() instanceof Exception cause) {
                throw cause;
            }
            throw exception;
        }
    }

    /**
     * 调用 listMine。
     *
     * @return 薄弱点视图
     * @throws Exception 调用失败时抛出
     */
    private List<?> listMine() throws Exception {
        return (List<?>) service.getClass().getMethod("listMine", Long.class).invoke(service, userId);
    }

    /**
     * 插入一条薄弱点事实。
     *
     * @param owner 用户 ID
     * @param topic 主题
     * @param lastSeen 最近出现时间
     */
    private void insertPoint(long owner, String topic, LocalDateTime lastSeen) {
        jdbcTemplate.update("INSERT INTO user_weak_point(user_id,topic,latest_score,hit_count,wrong_count,last_seen) "
                + "VALUES (?, ?, 50, 1, 1, ?)", owner, topic, lastSeen);
    }
}
