package com.interviewstar.platform.service.questions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.platform.security.JwtService;
import com.interviewstar.platform.security.UserPrincipal;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * 题库权限集成测试，使用真实 MySQL、Flyway、Spring Security 和 MockMvc 验证所有权及事务行为。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class QuestionPermissionServiceTest {

    private static final String TEST_SECRET = "test-only-secret-with-at-least-32-characters";

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("interviewstar")
            .withUsername("test")
            .withPassword("test")
            .withCommand("mysqld --log-bin-trust-function-creators=1");

    /**
     * 注册独立测试数据库、Redis 数据库和测试 JWT 密钥。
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
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private QuestionService questionService;

    @Autowired
    private QuestionBankQuestionService relationService;

    /**
     * 按外键依赖顺序清理本测试类的数据，避免不同用例互相影响。
     */
    @BeforeEach
    void cleanDatabase() {
        cleanQuestionData();
        jdbcTemplate.update("DROP TRIGGER IF EXISTS fail_question_outbox");
    }

    /**
     * 清理可能由事务测试创建的故障触发器。
     */
    @AfterEach
    void dropFailureTrigger() {
        jdbcTemplate.update("DROP TRIGGER IF EXISTS fail_question_outbox");
        SecurityContextHolder.clearContext();
    }

    /**
     * 验证普通用户不能修改官方题库，防止所有权校验误放行 SYSTEM 资源。
     */
    @Test
    void regularUserCannotModifyOfficialBank() throws Exception {
        long userId = insertUser("regular_user", "USER");
        long adminId = insertUser("bank_admin", "ADMIN");
        long bankId = insertBank("Official", "SYSTEM", null);

        mockMvc.perform(patch("/api/v1/question-banks/{id}", bankId)
                        .header("Authorization", bearer(userId, "regular_user", "USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Changed\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40101));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT title FROM question_bank WHERE id = ?", String.class, bankId)).isEqualTo("Official");

        mockMvc.perform(patch("/api/v1/question-banks/{id}", bankId)
                        .header("Authorization", bearer(adminId, "bank_admin", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Admin changed\"}"))
                .andExpect(status().isOk());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT title FROM question_bank WHERE id = ?", String.class, bankId)).isEqualTo("Admin changed");
    }

    /**
     * 验证个人题库所有者可以完成创建、修改、查询和删除的完整 CRUD。
     */
    @Test
    void ownerCanCreateUpdateAndDeletePersonalBank() throws Exception {
        long userId = insertUser("bank_owner", "USER");
        String authorization = bearer(userId, "bank_owner", "USER");

        MvcResult created = mockMvc.perform(post("/api/v1/question-banks")
                        .header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"My bank\",\"description\":\"personal\",\"picture\":\"cover.png\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data").isNumber())
                .andReturn();
        long bankId = responseJson(created).path("data").asLong();

        mockMvc.perform(patch("/api/v1/question-banks/{id}", bankId)
                        .header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Renamed\",\"status\":\"READY\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(true));

        mockMvc.perform(get("/api/v1/question-banks")
                        .param("scope", "MINE")
                        .header("Authorization", authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].id").value(bankId))
                .andExpect(jsonPath("$.data.records[0].title").value("Renamed"))
                .andExpect(jsonPath("$.data.records[0].ownerType").value("USER"));

        mockMvc.perform(delete("/api/v1/question-banks/{id}", bankId)
                        .header("Authorization", authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(true));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT deleted FROM question_bank WHERE id = ?", Integer.class, bankId)).isEqualTo(1);
    }

    /**
     * 验证其他用户的私有题库和题目统一返回 404，避免泄露资源存在性。
     */
    @Test
    void otherUsersPrivateResourcesReturnNotFound() throws Exception {
        long ownerId = insertUser("private_owner", "USER");
        long strangerId = insertUser("stranger_user", "USER");
        long bankId = insertBank("Private", "USER", ownerId);
        long questionId = insertQuestion("Private question", "USER", ownerId);
        insertRelation(bankId, questionId);
        String authorization = bearer(strangerId, "stranger_user", "USER");

        mockMvc.perform(get("/api/v1/question-banks/{id}/questions", bankId)
                        .header("Authorization", authorization))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40400));

        mockMvc.perform(patch("/api/v1/questions/{id}", questionId)
                        .header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"stolen\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40400));

        mockMvc.perform(get("/api/v1/question-banks")
                        .param("scope", "OFFICIAL")
                        .header("Authorization", authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
    }

    /**
     * 验证管理员可维护官方题目，而普通用户即使持有有效 JWT 也不能编辑。
     */
    @Test
    void adminCanCreateOfficialQuestionAndUserCannotEditIt() throws Exception {
        long adminId = insertUser("question_admin", "ADMIN");
        long userId = insertUser("question_user", "USER");
        long bankId = insertBank("Official", "SYSTEM", null);

        MvcResult created = mockMvc.perform(post("/api/v1/admin/question-banks/{id}/questions", bankId)
                        .header("Authorization", bearer(adminId, "question_admin", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(questionRequest("Official question", "original")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long questionId = responseJson(created).path("data").asLong();

        mockMvc.perform(patch("/api/v1/questions/{id}", questionId)
                        .header("Authorization", bearer(userId, "question_user", "USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"changed\"}"))
                .andExpect(status().isForbidden());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT content FROM question WHERE id = ?", String.class, questionId)).isEqualTo("Official question content");
    }

    /**
     * 验证关系绑定同时校验操作者所有权与题库题目归属兼容性。
     */
    @Test
    void relationshipBindingRejectsCrossUserAndMismatchedOwnership() throws Exception {
        long ownerId = insertUser("relation_owner", "USER");
        long otherId = insertUser("relation_other", "USER");
        long ownBankId = insertBank("Own bank", "USER", ownerId);
        long otherQuestionId = insertQuestion("Other question", "USER", otherId);
        long officialQuestionId = insertQuestion("Official question", "SYSTEM", null);
        String authorization = bearer(ownerId, "relation_owner", "USER");

        mockMvc.perform(post("/api/v1/questionBankQuestion/add/batch")
                        .header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "questionBankId", ownBankId,
                                "questionIdList", List.of(otherQuestionId)))))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/questionBankQuestion/add/batch")
                        .header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "questionBankId", ownBankId,
                                "questionIdList", List.of(officialQuestionId)))))
                .andExpect(status().isBadRequest());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM question_bank_question WHERE question_bank_id = ?",
                Integer.class, ownBankId)).isZero();
    }

    /**
     * 验证删除个人题库只级联删除不再被任何题库引用的个人题目。
     */
    @Test
    void bankDeletionDeletesOnlyOrphanedPersonalQuestions() throws Exception {
        long ownerId = insertUser("cascade_owner", "USER");
        long firstBankId = insertBank("First bank", "USER", ownerId);
        long secondBankId = insertBank("Second bank", "USER", ownerId);
        long orphanId = insertQuestion("Only first", "USER", ownerId);
        long sharedId = insertQuestion("Shared", "USER", ownerId);
        insertRelation(firstBankId, orphanId);
        insertRelation(firstBankId, sharedId);
        insertRelation(secondBankId, sharedId);

        mockMvc.perform(delete("/api/v1/question-banks/{id}", firstBankId)
                        .header("Authorization", bearer(ownerId, "cascade_owner", "USER")))
                .andExpect(status().isOk());

        assertThat(deletedFlag("question", orphanId)).isEqualTo(1);
        assertThat(deletedFlag("question", sharedId)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM question_bank_question WHERE question_bank_id = ?",
                Integer.class, firstBankId)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM question_bank_question WHERE question_bank_id = ? AND question_id = ?",
                Integer.class, secondBankId, sharedId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT event_type FROM question_index_outbox WHERE question_id = ? ORDER BY id DESC LIMIT 1",
                String.class, orphanId)).isEqualTo("DELETE");
    }

    /**
     * 验证手动删除题目会移除所有关系并写入 DELETE 索引事件。
     */
    @Test
    void questionDeletionRemovesRelationsAndWritesDeleteEvent() throws Exception {
        long ownerId = insertUser("delete_owner", "USER");
        long bankId = insertBank("Delete bank", "USER", ownerId);
        long questionId = insertQuestion("Delete question", "USER", ownerId);
        insertRelation(bankId, questionId);

        mockMvc.perform(delete("/api/v1/questions/{id}", questionId)
                        .header("Authorization", bearer(ownerId, "delete_owner", "USER")))
                .andExpect(status().isOk());

        assertThat(deletedFlag("question", questionId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM question_bank_question WHERE question_id = ?",
                Integer.class, questionId)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT event_type FROM question_index_outbox WHERE question_id = ?",
                String.class, questionId)).isEqualTo("DELETE");
    }

    /**
     * 验证题目新增和修改都会生成新的内容哈希及同事务 UPSERT 事件。
     */
    @Test
    void questionChangesWriteContentHashAndOutbox() throws Exception {
        long ownerId = insertUser("hash_owner", "USER");
        long bankId = insertBank("Hash bank", "USER", ownerId);
        String authorization = bearer(ownerId, "hash_owner", "USER");

        MvcResult created = mockMvc.perform(post("/api/v1/question-banks/{id}/questions", bankId)
                        .header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(questionRequest("Hash question", "answer one")))
                .andExpect(status().isOk())
                .andReturn();
        long questionId = responseJson(created).path("data").asLong();
        String originalHash = jdbcTemplate.queryForObject(
                "SELECT content_hash FROM question WHERE id = ?", String.class, questionId);
        assertThat(originalHash).hasSize(64);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT content_hash FROM question_index_outbox WHERE question_id = ? ORDER BY id DESC LIMIT 1",
                String.class, questionId)).isEqualTo(originalHash);

        mockMvc.perform(patch("/api/v1/questions/{id}", questionId)
                        .header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answer\":\"answer two\"}"))
                .andExpect(status().isOk());

        String updatedHash = jdbcTemplate.queryForObject(
                "SELECT content_hash FROM question WHERE id = ?", String.class, questionId);
        assertThat(updatedHash).hasSize(64).isNotEqualTo(originalHash);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT event_type FROM question_index_outbox WHERE question_id = ? ORDER BY id DESC LIMIT 1",
                String.class, questionId)).isEqualTo("UPSERT");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT content_hash FROM question_index_outbox WHERE question_id = ? ORDER BY id DESC LIMIT 1",
                String.class, questionId)).isEqualTo(updatedHash);
    }

    /**
     * 验证 outbox 写入失败时整个题目创建事务回滚，避免产生未索引的事实数据。
     */
    @Test
    void outboxFailureRollsBackQuestionCreation() throws Exception {
        long ownerId = insertUser("rollback_owner", "USER");
        long bankId = insertBank("Rollback bank", "USER", ownerId);
        jdbcTemplate.execute("CREATE TRIGGER fail_question_outbox BEFORE INSERT ON question_index_outbox "
                + "FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'forced outbox failure'");

        mockMvc.perform(post("/api/v1/question-banks/{id}/questions", bankId)
                        .header("Authorization", bearer(ownerId, "rollback_owner", "USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(questionRequest("Rollback question", "answer")))
                .andExpect(status().isInternalServerError());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM question WHERE title = 'Rollback question'", Integer.class)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM question_bank_question WHERE question_bank_id = ?",
                Integer.class, bankId)).isZero();
    }

    /**
     * 验证旧批量删除 Service 签名直接调用时也在事务内写入 DELETE 事件。
     */
    @Test
    void legacyBatchDeleteSignatureSharesTransactionWithOutbox() {
        long ownerId = insertUser("legacy_delete_owner", "USER");
        long bankId = insertBank("Legacy delete bank", "USER", ownerId);
        long questionId = insertQuestion("Legacy delete question", "USER", ownerId);
        insertRelation(bankId, questionId);
        authenticate(ownerId, "legacy_delete_owner", "USER");

        assertThatCode(() -> questionService.batchDeleteQuestions(List.of(questionId)))
                .doesNotThrowAnyException();

        assertThat(deletedFlag("question", questionId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM question_bank_question WHERE question_id = ?",
                Integer.class, questionId)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT event_type FROM question_index_outbox WHERE question_id = ?",
                String.class, questionId)).isEqualTo("DELETE");
    }

    /**
     * 验证旧批量删除入口在 outbox 故障时回滚题目和关系，避免部分提交。
     */
    @Test
    void legacyBatchDeleteSignatureRollsBackWhenOutboxFails() {
        long ownerId = insertUser("legacy_delete_rollback", "USER");
        long bankId = insertBank("Legacy rollback bank", "USER", ownerId);
        long questionId = insertQuestion("Legacy rollback question", "USER", ownerId);
        insertRelation(bankId, questionId);
        authenticate(ownerId, "legacy_delete_rollback", "USER");
        createOutboxFailureTrigger();

        assertThatThrownBy(() -> questionService.batchDeleteQuestions(List.of(questionId)))
                .isInstanceOf(Exception.class);

        assertThat(deletedFlag("question", questionId)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM question_bank_question WHERE question_id = ?",
                Integer.class, questionId)).isEqualTo(1);
    }

    /**
     * 验证旧批量解绑 Service 签名直接调用时也在事务内写入 UPSERT 事件。
     */
    @Test
    void legacyBatchRemoveSignatureSharesTransactionWithOutbox() {
        long ownerId = insertUser("legacy_remove_owner", "USER");
        long bankId = insertBank("Legacy remove bank", "USER", ownerId);
        long questionId = insertQuestion("Legacy remove question", "USER", ownerId);
        insertRelation(bankId, questionId);
        authenticate(ownerId, "legacy_remove_owner", "USER");

        assertThatCode(() -> relationService.batchRemoveQuestionsFromBank(List.of(questionId), bankId))
                .doesNotThrowAnyException();

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM question_bank_question WHERE question_id = ?",
                Integer.class, questionId)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT event_type FROM question_index_outbox WHERE question_id = ?",
                String.class, questionId)).isEqualTo("UPSERT");
    }

    /**
     * 验证旧批量解绑入口在 outbox 故障时回滚关系删除。
     */
    @Test
    void legacyBatchRemoveSignatureRollsBackWhenOutboxFails() {
        long ownerId = insertUser("legacy_remove_rollback", "USER");
        long bankId = insertBank("Legacy remove rollback bank", "USER", ownerId);
        long questionId = insertQuestion("Legacy remove rollback question", "USER", ownerId);
        insertRelation(bankId, questionId);
        authenticate(ownerId, "legacy_remove_rollback", "USER");
        createOutboxFailureTrigger();

        assertThatThrownBy(() -> relationService.batchRemoveQuestionsFromBank(List.of(questionId), bankId))
                .isInstanceOf(Exception.class);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM question_bank_question WHERE question_id = ?",
                Integer.class, questionId)).isEqualTo(1);
    }

    /**
     * 验证 DRAFT 官方题库中的题目不能通过旧单题接口匿名读取。
     */
    @Test
    void draftOfficialBankHidesDirectQuestionRead() throws Exception {
        long bankId = insertBank("Draft official bank", "SYSTEM", null);
        long questionId = insertQuestion("Draft official question", "SYSTEM", null);
        insertRelation(bankId, questionId);
        jdbcTemplate.update("UPDATE question_bank SET status = 'DRAFT' WHERE id = ?", bankId);

        mockMvc.perform(get("/api/v1/question/get/vo").param("id", String.valueOf(questionId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40400));
    }

    /**
     * 验证 DISABLED 官方题库中的题目不能通过旧单题接口匿名读取。
     */
    @Test
    void disabledOfficialBankHidesDirectQuestionRead() throws Exception {
        long bankId = insertBank("Disabled official bank", "SYSTEM", null);
        long questionId = insertQuestion("Disabled official question", "SYSTEM", null);
        insertRelation(bankId, questionId);
        jdbcTemplate.update("UPDATE question_bank SET status = 'DISABLED' WHERE id = ?", bankId);

        mockMvc.perform(get("/api/v1/question/get/vo").param("id", String.valueOf(questionId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40400));
    }

    /**
     * 验证共享到 READY 官方题库的题目仍可读，并保留旧孤立官方题的兼容读取。
     */
    @Test
    void sharedReadyAndLegacyOrphanOfficialQuestionsRemainReadable() throws Exception {
        long disabledBankId = insertBank("Shared disabled bank", "SYSTEM", null);
        long readyBankId = insertBank("Shared ready bank", "SYSTEM", null);
        long sharedQuestionId = insertQuestion("Shared ready question", "SYSTEM", null);
        long orphanQuestionId = insertQuestion("Legacy orphan official", "SYSTEM", null);
        jdbcTemplate.update("UPDATE question_bank SET status = 'DISABLED' WHERE id = ?", disabledBankId);
        insertRelation(disabledBankId, sharedQuestionId);
        insertRelation(readyBankId, sharedQuestionId);

        mockMvc.perform(get("/api/v1/question/get/vo").param("id", String.valueOf(sharedQuestionId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(sharedQuestionId));
        mockMvc.perform(get("/api/v1/question/get/vo").param("id", String.valueOf(orphanQuestionId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(orphanQuestionId));
    }

    /**
     * 验证异常官方题库到他人私有题的关系不会让普通列表泄露题目。
     */
    @Test
    void abnormalOfficialBankRelationCannotLeakPrivateQuestionInLists() throws Exception {
        long otherId = insertUser("abnormal_relation_owner", "USER");
        long officialBankId = insertBank("Abnormal official bank", "SYSTEM", null);
        long privateQuestionId = insertQuestion("Abnormal private question", "USER", otherId);
        insertRelation(officialBankId, privateQuestionId);

        mockMvc.perform(get("/api/v1/question-banks/{id}/questions", officialBankId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
        mockMvc.perform(post("/api/v1/question/list/page/vo")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"questionBankId\":" + officialBankId + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
        mockMvc.perform(post("/api/v1/question/list/page/vo")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
    }

    /**
     * 验证 AI 只读门面仅返回官方和当前用户题目，并且接口不暴露任何写方法。
     */
    @Test
    void facadeReturnsOnlyAccessibleQuestionsAndHasNoWriteMethods() throws Exception {
        long ownerId = insertUser("facade_owner", "USER");
        long otherId = insertUser("facade_other", "USER");
        long officialId = insertQuestion("Facade official", "SYSTEM", null);
        long ownId = insertQuestion("Facade own", "USER", ownerId);
        long hiddenId = insertQuestion("Facade hidden", "USER", otherId);
        insertRelation(insertBank("Facade official bank", "SYSTEM", null), officialId);
        insertRelation(insertBank("Facade own bank", "USER", ownerId), ownId);
        insertRelation(insertBank("Facade hidden bank", "USER", otherId), hiddenId);

        Class<?> facadeClass = loadRequiredClass(
                "com.interviewstar.platform.service.questions.QuestionQueryFacade");
        Class<?> queryClass = loadRequiredClass(
                "com.interviewstar.platform.model.dto.questions.QuestionQuery");
        Object facade = applicationContext.getBean(facadeClass);
        Object query = queryClass.getConstructor().newInstance();
        queryClass.getMethod("setCurrent", int.class).invoke(query, 1);
        queryClass.getMethod("setPageSize", int.class).invoke(query, 20);
        Method search = facadeClass.getMethod("searchAccessible", Long.class, queryClass);
        Page<?> result = (Page<?>) search.invoke(facade, ownerId, query);
        assertThat(result.getRecords()).extracting("id").containsExactlyInAnyOrder(officialId, ownId);

        Method find = facadeClass.getMethod("findAccessible", Long.class, Collection.class);
        List<?> found = (List<?>) find.invoke(facade, ownerId, List.of(officialId, ownId, hiddenId));
        assertThat(found).extracting("id").containsExactlyInAnyOrder(officialId, ownId);
        assertThat(facadeClass.getMethods())
                .noneMatch(method -> method.getName().matches(".*(save|insert|update|delete|remove).*"));
    }

    /**
     * 验证旧题库、题目和关系接口仍可使用统一的统一返回结构完成业务流程。
     */
    @Test
    void legacyQuestionEndpointsRemainAvailable() throws Exception {
        long adminId = insertUser("legacy_admin", "ADMIN");
        String authorization = bearer(adminId, "legacy_admin", "ADMIN");

        MvcResult bankResult = mockMvc.perform(post("/api/v1/questionBank/add")
                        .header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Legacy bank\",\"description\":\"old API\"}"))
                .andExpect(status().isOk())
                .andReturn();
        long bankId = responseJson(bankResult).path("data").asLong();
        MvcResult questionResult = mockMvc.perform(post("/api/v1/question/add")
                        .header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(questionRequest("Legacy question", "legacy answer")))
                .andExpect(status().isOk())
                .andReturn();
        long questionId = responseJson(questionResult).path("data").asLong();

        mockMvc.perform(post("/api/v1/questionBankQuestion/add/batch")
                        .header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "questionBankId", bankId,
                                "questionIdList", List.of(questionId)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(true));

        mockMvc.perform(get("/api/v1/questionBank/get/vo")
                        .param("id", String.valueOf(bankId))
                        .param("needQueryQuestionList", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.questionPage.records[0].id").value(questionId));

        mockMvc.perform(post("/api/v1/question/list/page/vo/sentinel")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"current\":1,\"pageSize\":10}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].title").value("Legacy question"));
    }

    /**
     * 清理题库领域表，确保用户表也可安全删除。
     */
    private void cleanQuestionData() {
        jdbcTemplate.update("DELETE FROM question_index_outbox");
        jdbcTemplate.update("DELETE FROM question_bank_question");
        jdbcTemplate.update("DELETE FROM question");
        jdbcTemplate.update("DELETE FROM question_import_task");
        jdbcTemplate.update("DELETE FROM question_bank");
        jdbcTemplate.update("DELETE FROM membership_order");
        jdbcTemplate.update("DELETE FROM interview_quota_usage");
        jdbcTemplate.update("DELETE FROM users");
    }

    /**
     * 插入指定角色的有效用户并返回数据库主键。
     *
     * @param account 用户账号
     * @param role 用户角色
     * @return 用户 ID
     */
    private long insertUser(String account, String role) {
        jdbcTemplate.update("INSERT INTO users(username, password_hash, role, status) VALUES (?, ?, ?, 'ENABLED')",
                account, "$2a$10$abcdefghijklmnopqrstuuV0WvH8D6n6G3F7Y7W7J2Y4R5M6Y7V8G2", role);
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE username = ?", Long.class, account);
    }

    /**
     * 插入具有指定归属的题库。
     *
     * @param title 题库标题
     * @param ownerType SYSTEM 或 USER
     * @param ownerId 个人题库所有者 ID
     * @return 题库 ID
     */
    private long insertBank(String title, String ownerType, Long ownerId) {
        String visibility = "SYSTEM".equals(ownerType) ? "PUBLIC" : "PRIVATE";
        jdbcTemplate.update("INSERT INTO question_bank(title, owner_type, owner_id, visibility, status, created_by) "
                        + "VALUES (?, ?, ?, ?, 'READY', ?)",
                title, ownerType, ownerId, visibility, ownerId);
        return jdbcTemplate.queryForObject("SELECT id FROM question_bank WHERE title = ? ORDER BY id DESC LIMIT 1",
                Long.class, title);
    }

    /**
     * 插入具有完整必填字段的题目。
     *
     * @param title 题目标题
     * @param ownerType SYSTEM 或 USER
     * @param ownerId 个人题目所有者 ID
     * @return 题目 ID
     */
    private long insertQuestion(String title, String ownerType, Long ownerId) {
        jdbcTemplate.update("INSERT INTO question(title, content, answer, tags_json, skills_json, question_type, "
                        + "difficulty, owner_type, owner_id, content_hash, source_type, created_by) "
                        + "VALUES (?, ?, 'reference answer', '[\"java\"]', '[\"spring\"]', 'BASIC', 'MEDIUM', "
                        + "?, ?, ?, 'ADMIN', ?)",
                title, title + " content", ownerType, ownerId, "a".repeat(64), ownerId);
        return jdbcTemplate.queryForObject("SELECT id FROM question WHERE title = ? ORDER BY id DESC LIMIT 1",
                Long.class, title);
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
     * 查询指定记录的逻辑删除标记。
     *
     * @param table 表名，仅限测试中的固定值
     * @param id 记录 ID
     * @return deleted 字段值
     */
    private int deletedFlag(String table, long id) {
        assertThat(table).isIn("question", "question_bank");
        return jdbcTemplate.queryForObject("SELECT deleted FROM " + table + " WHERE id = ?", Integer.class, id);
    }

    /**
     * 生成符合新字段模型的创建题目 JSON。
     *
     * @param title 题目标题
     * @param answer 参考答案
     * @return JSON 请求体
     */
    private String questionRequest(String title, String answer) {
        var request = objectMapper.createObjectNode();
        request.put("title", title);
        request.put("content", title + " content");
        request.put("answer", answer);
        request.put("questionType", "BASIC");
        request.put("difficulty", "MEDIUM");
        request.putArray("tags").add("java");
        return request.toString();
    }

    /**
     * 创建只会让 outbox 插入失败的数据库触发器，用于验证事务回滚。
     */
    private void createOutboxFailureTrigger() {
        jdbcTemplate.execute("CREATE TRIGGER fail_question_outbox BEFORE INSERT ON question_index_outbox "
                + "FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'forced outbox failure'");
    }

    /**
     * 在测试线程安全上下文中设置指定用户，供旧 Service 签名读取当前身份。
     *
     * @param userId 用户 ID
     * @param account 用户账号
     * @param role 用户角色
     */
    private void authenticate(long userId, String account, String role) {
        UserPrincipal principal = new UserPrincipal(userId, account, role);
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken(principal, null, principal.authorities()));
    }

    /**
     * 生成测试用户 Bearer 请求头值。
     *
     * @param userId 用户 ID
     * @param account 用户账号
     * @param role 用户角色
     * @return Authorization 请求头
     */
    private String bearer(long userId, String account, String role) {
        return "Bearer " + jwtService.generateToken(new UserPrincipal(userId, account, role));
    }

    /**
     * 加载测试所需类型，将尚未实现的类转换为明确的断言失败而非测试错误。
     *
     * @param className 完整类名
     * @return 已加载类型
     */
    private Class<?> loadRequiredClass(String className) {
        try {
            return Class.forName(className);
        } catch (ClassNotFoundException exception) {
            return org.assertj.core.api.Assertions.fail("Required production type is missing: " + className, exception);
        }
    }

    /**
     * 将 MockMvc 响应解析为 JSON。
     *
     * @param result MockMvc 结果
     * @return JSON 根节点
     * @throws Exception JSON 解析失败时抛出
     */
    private JsonNode responseJson(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
