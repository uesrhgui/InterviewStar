package com.interviewstar.platform.service.questions;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewstar.platform.model.dto.questions.QuestionBankQuestionAddRequest;
import com.interviewstar.platform.model.entity.users.User;
import com.interviewstar.platform.service.users.UserService;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * 题库并发一致性测试，以受控线程交错验证绑定与删除不会留下已删题目的活动关系。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Testcontainers
@SpringBootTest
@ActiveProfiles("test")
@Import(QuestionConcurrencyTest.ConcurrencyBarrierAspect.class)
class QuestionConcurrencyTest {

    private static final String TEST_SECRET = "test-only-secret-with-at-least-32-characters";
    private static final AtomicBoolean ARMED = new AtomicBoolean();
    private static volatile CountDownLatch deleteReached = new CountDownLatch(1);
    private static volatile CountDownLatch bindingAttempt = new CountDownLatch(1);
    private static volatile CountDownLatch allowDelete = new CountDownLatch(1);

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("interviewstar")
            .withUsername("test")
            .withPassword("test");

    /**
     * 注册独立 MySQL、Redis 和测试 JWT 配置。
     *
     * @param registry Spring 动态属性注册器
     */
    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.datasource.driver-class-name", MYSQL::getDriverClassName);
        registry.add("spring.flyway.enabled", () -> true);
        registry.add("spring.data.redis.host", () -> "localhost");
        registry.add("spring.data.redis.port", () -> 6379);
        registry.add("spring.data.redis.database", () -> 15);
        registry.add("platform.jwt.secret", () -> TEST_SECRET);
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserService userService;

    @Autowired
    private QuestionBankService questionBankService;

    @Autowired
    private QuestionBankQuestionService relationService;

    private ExecutorService executor;

    /**
     * 清理事实表并重置并发闩锁。
     */
    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM question_index_outbox");
        jdbcTemplate.update("DELETE FROM question_bank_question");
        jdbcTemplate.update("DELETE FROM question");
        jdbcTemplate.update("DELETE FROM question_import_task");
        jdbcTemplate.update("DELETE FROM question_bank");
        jdbcTemplate.update("DELETE FROM membership_order");
        jdbcTemplate.update("DELETE FROM interview_quota_usage");
        jdbcTemplate.update("DELETE FROM users");
        deleteReached = new CountDownLatch(1);
        bindingAttempt = new CountDownLatch(1);
        allowDelete = new CountDownLatch(1);
        ARMED.set(false);
        executor = Executors.newFixedThreadPool(2);
    }

    /**
     * 释放测试闩锁并停止线程，避免失败用例留下阻塞任务。
     */
    @AfterEach
    void tearDown() {
        ARMED.set(false);
        allowDelete.countDown();
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    /**
     * 验证删除题库与向另一题库绑定同一题交错时，最终不会出现已删题目的活动关系。
     */
    @Test
    void bindingAndBankDeletionCannotLeaveRelationToDeletedQuestion() throws Exception {
        long ownerId = insertUser("concurrency_owner");
        long firstBankId = insertBank("Concurrency first bank", ownerId);
        long secondBankId = insertBank("Concurrency second bank", ownerId);
        long questionId = insertQuestion("Concurrency shared question", ownerId);
        insertRelation(firstBankId, questionId);
        User owner = userService.getById(ownerId);
        ARMED.set(true);

        Future<?> deletion = executor.submit(() -> {
            questionBankService.deleteQuestionBank(firstBankId, owner);
            return null;
        });
        assertThat(deleteReached.await(5, TimeUnit.SECONDS)).isTrue();

        Future<?> binding = executor.submit(() -> {
            QuestionBankQuestionAddRequest request = new QuestionBankQuestionAddRequest();
            request.setQuestionBankId(secondBankId);
            request.setQuestionId(questionId);
            relationService.createRelation(request, owner);
            return null;
        });
        assertThat(bindingAttempt.await(5, TimeUnit.SECONDS)).isTrue();
        waitForBindingBeforeRelease(binding);
        allowDelete.countDown();

        deletion.get(10, TimeUnit.SECONDS);
        try {
            binding.get(10, TimeUnit.SECONDS);
        } catch (ExecutionException expectedAfterSerialization) {
            // 删除先提交时，绑定必须在锁内重新发现题目已删除并失败。
        } finally {
            ARMED.set(false);
        }

        assertThat(jdbcTemplate.queryForObject(
                "SELECT deleted FROM question WHERE id = ?", Integer.class, questionId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM question_bank_question WHERE question_id = ?",
                Integer.class, questionId)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT event_type FROM question_index_outbox WHERE question_id = ? ORDER BY id DESC LIMIT 1",
                String.class, questionId)).isEqualTo("DELETE");
    }

    /**
     * 给未加锁实现一次完成绑定的条件等待机会；加锁实现会在题目锁处等待。
     *
     * @param binding 绑定任务
     * @throws Exception 等待被中断或绑定提前失败时抛出
     */
    private void waitForBindingBeforeRelease(Future<?> binding) throws Exception {
        try {
            binding.get(300, TimeUnit.MILLISECONDS);
        } catch (TimeoutException expectedWhenSerialized) {
            // 主线程随后释放删除事务，绑定任务继续执行并重新校验题目状态。
        } catch (ExecutionException ignored) {
            // 提前失败的绑定同样由最终数据库不变量验证。
        }
    }

    /**
     * 插入测试用户。
     *
     * @param account 用户账号
     * @return 用户 ID
     */
    private long insertUser(String account) {
        jdbcTemplate.update("INSERT INTO users(username, password_hash, role, status) VALUES (?, ?, 'USER', 'ENABLED')",
                account, "$2a$10$abcdefghijklmnopqrstuuV0WvH8D6n6G3F7Y7W7J2Y4R5M6Y7V8G2");
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE username = ?", Long.class, account);
    }

    /**
     * 插入个人 READY 题库。
     *
     * @param title 题库标题
     * @param ownerId 所有者 ID
     * @return 题库 ID
     */
    private long insertBank(String title, long ownerId) {
        jdbcTemplate.update("INSERT INTO question_bank(title, owner_type, owner_id, visibility, status, created_by) "
                + "VALUES (?, 'USER', ?, 'PRIVATE', 'READY', ?)", title, ownerId, ownerId);
        return jdbcTemplate.queryForObject("SELECT id FROM question_bank WHERE title = ?", Long.class, title);
    }

    /**
     * 插入个人题目。
     *
     * @param title 题目标题
     * @param ownerId 所有者 ID
     * @return 题目 ID
     */
    private long insertQuestion(String title, long ownerId) {
        jdbcTemplate.update("INSERT INTO question(title, content, question_type, difficulty, owner_type, owner_id, "
                        + "content_hash, source_type, created_by) VALUES (?, ?, 'BASIC', 'MEDIUM', 'USER', ?, ?, "
                        + "'ADMIN', ?)", title, title + " content", ownerId, "a".repeat(64), ownerId);
        return jdbcTemplate.queryForObject("SELECT id FROM question WHERE title = ?", Long.class, title);
    }

    /**
     * 插入题库题目关系。
     *
     * @param bankId 题库 ID
     * @param questionId 题目 ID
     */
    private void insertRelation(long bankId, long questionId) {
        jdbcTemplate.update("INSERT INTO question_bank_question(question_bank_id, question_id) VALUES (?, ?)",
                bankId, questionId);
    }

    /**
     * 并发测试切面，只在当前用例武装时控制删除与绑定交错，不改变正常业务结果。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Aspect
    static class ConcurrencyBarrierAspect {

        /**
         * 在 DELETE outbox 写入前暂停删除事务，使测试能在题目已标记删除后尝试并发绑定。
         *
         * @param joinPoint 原方法调用
         * @return 原方法结果
         * @throws Throwable 原方法或闩锁异常
         */
        @Around("execution(* com.interviewstar.platform.service.questions.QuestionIndexOutboxService.recordDelete(..))")
        Object pauseDelete(ProceedingJoinPoint joinPoint) throws Throwable {
            if (ARMED.get()) {
                deleteReached.countDown();
                if (!allowDelete.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Timed out waiting to release deletion");
                }
            }
            return joinPoint.proceed();
        }

        /**
         * 标记绑定已经进入关系权限校验，确保主线程在释放删除前启动并发路径。
         *
         * @param joinPoint 原方法调用
         * @return 原方法结果
         * @throws Throwable 原方法异常
         */
        @Around("execution(* com.interviewstar.platform.service.questions.QuestionPermissionService.validateRelation*(..))")
        Object signalBinding(ProceedingJoinPoint joinPoint) throws Throwable {
            if (ARMED.get()) {
                bindingAttempt.countDown();
            }
            return joinPoint.proceed();
        }
    }
}
