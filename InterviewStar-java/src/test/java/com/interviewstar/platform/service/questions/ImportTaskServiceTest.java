package com.interviewstar.platform.service.questions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.platform.model.entity.users.User;
import com.interviewstar.platform.security.JwtService;
import com.interviewstar.platform.security.UserPrincipal;
import com.interviewstar.platform.service.users.UserService;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * 文件导入集成测试，使用真实 MySQL、文件提取和异步任务流程验证幂等、安全、配额及落库一致性。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(ImportTaskServiceTest.ImportBarrierAspect.class)
class ImportTaskServiceTest {

    private static final String TEST_SECRET = "test-only-secret-with-at-least-32-characters";
    private static final AtomicBoolean STORAGE_BARRIER = new AtomicBoolean();
    private static final AtomicBoolean QUESTION_BARRIER = new AtomicBoolean();
    private static volatile CountDownLatch storageReady = new CountDownLatch(2);
    private static volatile CountDownLatch storageRelease = new CountDownLatch(1);
    private static volatile CountDownLatch questionReady = new CountDownLatch(1);
    private static volatile CountDownLatch questionRelease = new CountDownLatch(1);
    private static final String VALID_JSON = "[{\"content\":\"这是一个完整且长度足够的面试问题\","
            + "\"reference\":\"这是内容足够完整的参考答案\",\"difficulty\":\"medium\",\"type\":\"project\","
            + "\"skills\":[\"Java\",\"Spring\"]}]";

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("interviewstar")
            .withUsername("test")
            .withPassword("test")
            .withCommand("mysqld --log-bin-trust-function-creators=1");

    @TempDir
    static java.nio.file.Path uploadDirectory;

    /**
     * 注册独立数据库、上传目录、JWT 和框架上传上限。
     *
     * @param registry Spring 动态属性注册器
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
        registry.add("platform.jwt.secret", () -> TEST_SECRET);
        registry.add("platform.import-task.storage-dir", () -> uploadDirectory.toString());
        registry.add("spring.servlet.multipart.max-file-size", () -> "40MB");
        registry.add("spring.servlet.multipart.max-request-size", () -> "40MB");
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
    private UserService userService;

    @Autowired
    private QuestionBankService questionBankService;

    @MockitoBean
    private ChatModel chatModel;

    /**
     * 清理数据库并为每个用例设置默认合法模型响应。
     */
    @BeforeEach
    void setUp() {
        cleanDatabase();
        jdbcTemplate.update("DROP TRIGGER IF EXISTS fail_import_completion");
        jdbcTemplate.update("DROP TRIGGER IF EXISTS fail_import_extracting");
        STORAGE_BARRIER.set(false);
        QUESTION_BARRIER.set(false);
        storageReady = new CountDownLatch(2);
        storageRelease = new CountDownLatch(1);
        questionReady = new CountDownLatch(1);
        questionRelease = new CountDownLatch(1);
        reset(chatModel);
        stubModel(VALID_JSON);
    }

    /**
     * 等待失败用例可能留下的异步任务结束，避免污染后续测试。
     */
    @AfterEach
    void waitForTasks() throws Exception {
        STORAGE_BARRIER.set(false);
        QUESTION_BARRIER.set(false);
        storageRelease.countDown();
        questionRelease.countDown();
        List<Long> ids = jdbcTemplate.queryForList("SELECT id FROM question_import_task", Long.class);
        for (Long id : ids) {
            awaitTask(id);
        }
        jdbcTemplate.update("DROP TRIGGER IF EXISTS fail_import_completion");
        jdbcTemplate.update("DROP TRIGGER IF EXISTS fail_import_extracting");
    }

    /**
     * 验证合法 Markdown 导入后题目、关系、任务计数、模型追踪和 outbox 完全一致。
     */
    @Test
    void validMarkdownImportPersistsAllFacts() throws Exception {
        long userId = insertUser("import_owner", "USER");
        long bankId = insertBank("Import bank", userId);

        long taskId = upload(bankId, userId, "import_owner", markdown("questions.md", "题库原文"), "valid-key");
        assertThat(awaitTask(taskId)).isEqualTo("SUCCESS");

        assertThat(count("question", "import_task_id = " + taskId)).isEqualTo(1);
        assertThat(count("question_bank_question", "question_bank_id = " + bankId)).isEqualTo(1);
        assertThat(count("question_index_outbox", "question_id IN (SELECT id FROM question WHERE import_task_id = "
                + taskId + ") AND event_type = 'UPSERT'")).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT question_type FROM question WHERE import_task_id = ?", String.class, taskId))
                .isEqualTo("EXPERIENCE");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT source_type FROM question WHERE import_task_id = ?", String.class, taskId))
                .isEqualTo("IMPORT");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT LENGTH(content_hash) FROM question WHERE import_task_id = ?", Integer.class, taskId))
                .isEqualTo(64);
        assertTaskCounts(taskId, 1, 1, 0, 1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM question_bank WHERE id = ?", String.class, bankId)).isEqualTo("READY");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT model_name FROM question_import_task WHERE id = ?", String.class, taskId))
                .isEqualTo("qwen-plus");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT prompt_version FROM question_import_task WHERE id = ?", String.class, taskId)).isNotBlank();
    }

    /**
     * 验证同一用户重复幂等键和相同文件返回原任务，不重复创建题目。
     */
    @Test
    void sameUserSameIdempotencyKeyReturnsOriginalTask() throws Exception {
        long userId = insertUser("idempotent_owner", "USER");
        long bankId = insertBank("Idempotent bank", userId);

        long first = uploadAndAwait(bankId, userId, "idempotent_owner", markdown("same.md", "相同内容"), "same-key");
        long second = uploadAndAwait(bankId, userId, "idempotent_owner", markdown("same.md", "相同内容"), "same-key");

        assertThat(second).isEqualTo(first);
        assertThat(count("question_import_task", "id = " + first)).isEqualTo(1);
        assertThat(count("question", "import_task_id = " + first)).isEqualTo(1);
    }

    /**
     * 验证同一幂等键对应不同文件时返回 409，不覆盖原任务。
     */
    @Test
    void sameIdempotencyKeyWithDifferentFileReturnsConflict() throws Exception {
        long userId = insertUser("conflict_owner", "USER");
        long bankId = insertBank("Conflict bank", userId);
        long original = uploadAndAwait(bankId, userId, "conflict_owner", markdown("one.md", "第一版"), "conflict-key");

        mockMvc.perform(multipart("/api/v1/question-banks/{bankId}/imports", bankId)
                        .file(markdown("two.md", "第二版"))
                        .header("Idempotency-Key", "conflict-key")
                        .header("Authorization", bearer(userId, "conflict_owner", "USER")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40900));

        assertThat(count("question_import_task", "user_id = " + userId)).isEqualTo(1);
        assertThat(count("question", "import_task_id = " + original)).isEqualTo(1);
    }

    /**
     * 验证不同用户可以使用相同幂等键，任务和题目所有权相互隔离。
     */
    @Test
    void differentUsersCanShareIdempotencyKey() throws Exception {
        long firstUser = insertUser("first_import_user", "USER");
        long secondUser = insertUser("second_import_user", "USER");
        long firstBank = insertBank("First user bank", firstUser);
        long secondBank = insertBank("Second user bank", secondUser);

        long firstTask = uploadAndAwait(firstBank, firstUser, "first_import_user", markdown("shared.md", "相同文件"),
                "shared-key");
        long secondTask = uploadAndAwait(secondBank, secondUser, "second_import_user", markdown("shared.md", "相同文件"),
                "shared-key");

        assertThat(secondTask).isNotEqualTo(firstTask);
        assertThat(count("question_import_task", "idempotency_key = 'shared-key'")).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT owner_id FROM question WHERE import_task_id = ?", Long.class, firstTask)).isEqualTo(firstUser);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT owner_id FROM question WHERE import_task_id = ?", Long.class, secondTask)).isEqualTo(secondUser);
    }

    /**
     * 验证相同用户、题库和文件哈希在更换幂等键后仍返回原任务。
     */
    @Test
    void sameFileSameBankWithNewKeyReturnsOriginalTask() throws Exception {
        long userId = insertUser("file_hash_owner", "USER");
        long bankId = insertBank("File hash bank", userId);

        long first = uploadAndAwait(bankId, userId, "file_hash_owner", markdown("hash.md", "相同哈希"), "hash-key-1");
        long second = uploadAndAwait(bankId, userId, "file_hash_owner", markdown("renamed.md", "相同哈希"), "hash-key-2");

        assertThat(second).isEqualTo(first);
        assertThat(count("question_import_task", "question_bank_id = " + bankId)).isEqualTo(1);
        assertThat(count("question", "import_task_id = " + first)).isEqualTo(1);
    }

    /**
     * 验证路径穿越文件名被拒绝，且不会创建任务或存储文件。
     */
    @Test
    void pathTraversalFilenameIsRejected() throws Exception {
        long userId = insertUser("path_owner", "USER");
        long bankId = insertBank("Path bank", userId);

        mockMvc.perform(multipart("/api/v1/question-banks/{bankId}/imports", bankId)
                        .file(markdown("../../escape.md", "恶意文件名"))
                        .header("Idempotency-Key", "path-key")
                        .header("Authorization", bearer(userId, "path_owner", "USER")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));

        assertThat(count("question_import_task", "user_id = " + userId)).isZero();
        assertThat(uploadDirectory.resolve("escape.md")).doesNotExist();
    }

    /**
     * 验证空文件在调用模型前被拒绝。
     */
    @Test
    void emptyFileIsRejected() throws Exception {
        long userId = insertUser("empty_owner", "USER");
        long bankId = insertBank("Empty bank", userId);

        mockMvc.perform(multipart("/api/v1/question-banks/{bankId}/imports", bankId)
                        .file(markdown("empty.md", ""))
                        .header("Idempotency-Key", "empty-key")
                        .header("Authorization", bearer(userId, "empty_owner", "USER")))
                .andExpect(status().isBadRequest());

        assertThat(count("question_import_task", "user_id = " + userId)).isZero();
    }

    /**
     * 验证超过 32MB 的文件返回明确参数错误且不创建导入任务。
     */
    @Test
    void oversizedFileIsRejected() throws Exception {
        long userId = insertUser("oversize_owner", "USER");
        long bankId = insertBank("Oversize bank", userId);
        byte[] oversized = new byte[32 * 1024 * 1024 + 1];
        MockMultipartFile file = new MockMultipartFile("file", "large.md", "text/markdown", oversized);

        mockMvc.perform(multipart("/api/v1/question-banks/{bankId}/imports", bankId)
                        .file(file)
                        .header("Idempotency-Key", "oversize-key")
                        .header("Authorization", bearer(userId, "oversize_owner", "USER")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("32MB")));

        assertThat(count("question_import_task", "user_id = " + userId)).isZero();
    }

    /**
     * 验证扩展名、声明 MIME 与实际文件签名不一致时被拒绝。
     */
    @Test
    void mimeMismatchIsRejected() throws Exception {
        long userId = insertUser("mime_owner", "USER");
        long bankId = insertBank("Mime bank", userId);
        MockMultipartFile file = new MockMultipartFile("file", "fake.pdf", "text/plain",
                "%PDF-1.4\nnot really pdf".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/v1/question-banks/{bankId}/imports", bankId)
                        .file(file)
                        .header("Idempotency-Key", "mime-key")
                        .header("Authorization", bearer(userId, "mime_owner", "USER")))
                .andExpect(status().isBadRequest());

        assertThat(count("question_import_task", "user_id = " + userId)).isZero();
    }

    /**
     * 验证畸形 JSON 重试后任务失败，且不产生题目、关系或 outbox 脏数据。
     */
    @Test
    void malformedJsonProducesFailedTaskWithoutDirtyRows() throws Exception {
        long userId = insertUser("malformed_owner", "USER");
        long bankId = insertBank("Malformed bank", userId);
        stubModel("not-json");

        long taskId = upload(bankId, userId, "malformed_owner", markdown("broken.md", "损坏内容"), "broken-key");
        assertThat(awaitTask(taskId)).isEqualTo("FAILED");

        assertThat(count("question", "import_task_id = " + taskId)).isZero();
        assertThat(count("question_bank_question", "question_bank_id = " + bankId)).isZero();
        assertThat(count("question_index_outbox", "question_id IN (SELECT id FROM question WHERE import_task_id = "
                + taskId + ")")).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT error_summary FROM question_import_task WHERE id = ?", String.class, taskId)).isNotBlank();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT llm_call_count FROM question_import_task WHERE id = ?", Integer.class, taskId)).isEqualTo(2);
    }

    /**
     * 验证部分题目校验失败时仅成功题目落库，任务为 PARTIAL_SUCCESS 且失败原因可查询。
     */
    @Test
    void invalidQuestionProducesPartialSuccessAndVisibleErrors() throws Exception {
        long userId = insertUser("partial_owner", "USER");
        long bankId = insertBank("Partial bank", userId);
        String partialJson = VALID_JSON.substring(0, VALID_JSON.length() - 1)
                + ",{\"content\":\"短\",\"reference\":\"\",\"difficulty\":\"easy\",\"type\":\"basic\","
                + "\"skills\":[\"Java\"]}]";
        stubModel(partialJson);

        long taskId = uploadAndAwait(bankId, userId, "partial_owner", markdown("partial.md", "部分有效"), "partial-key");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM question_import_task WHERE id = ?", String.class, taskId))
                .isEqualTo("PARTIAL_SUCCESS");
        assertTaskCounts(taskId, 2, 1, 1, 1);
        assertThat(count("question", "import_task_id = " + taskId)).isEqualTo(1);
        assertThat(count("question_index_outbox", "question_id IN (SELECT id FROM question WHERE import_task_id = "
                + taskId + ")")).isEqualTo(1);

        mockMvc.perform(get("/api/v1/imports/{taskId}", taskId)
                        .header("Authorization", bearer(userId, "partial_owner", "USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.errorSummary").isNotEmpty());
    }

    /**
     * 验证其他用户不能查询导入任务详情。
     */
    @Test
    void otherUserCannotReadImportTask() throws Exception {
        long ownerId = insertUser("task_owner", "USER");
        long strangerId = insertUser("task_stranger", "USER");
        long bankId = insertBank("Task private bank", ownerId);
        long taskId = uploadAndAwait(bankId, ownerId, "task_owner", markdown("private.md", "私有导入"), "private-key");

        mockMvc.perform(get("/api/v1/imports/{taskId}", taskId)
                        .header("Authorization", bearer(strangerId, "task_stranger", "USER")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40400));
    }

    /**
     * 验证 DOCX 仍通过复制的旧 POI 加载器提取文本并完成导入。
     */
    @Test
    void docxUploadUsesLegacyLoader() throws Exception {
        long userId = insertUser("docx_owner", "USER");
        long bankId = insertBank("Docx bank", userId);
        MockMultipartFile file = new MockMultipartFile("file", "questions.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document", createDocx());

        long taskId = uploadAndAwait(bankId, userId, "docx_owner", file, "docx-key");

        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM question_import_task WHERE id = ?", String.class, taskId)).isEqualTo("SUCCESS");
        assertThat(count("question", "import_task_id = " + taskId)).isEqualTo(1);
    }

    /**
     * 验证 PDF 仍通过复制的旧 PDFBox 加载器提取文本并完成导入。
     */
    @Test
    void pdfUploadUsesLegacyLoader() throws Exception {
        long userId = insertUser("pdf_owner", "USER");
        long bankId = insertBank("Pdf bank", userId);
        MockMultipartFile file = new MockMultipartFile("file", "questions.pdf", "application/pdf", createPdf(1));

        long taskId = uploadAndAwait(bankId, userId, "pdf_owner", file, "pdf-key");

        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM question_import_task WHERE id = ?", String.class, taskId)).isEqualTo("SUCCESS");
        assertThat(count("question", "import_task_id = " + taskId)).isEqualTo(1);
    }

    /**
     * 验证 PDF 超过 200 页时任务明确失败且不调用模型或写入题目。
     */
    @Test
    void pdfOverTwoHundredPagesFailsQuota() throws Exception {
        long userId = insertUser("pdf_quota_owner", "USER");
        long bankId = insertBank("Pdf quota bank", userId);
        MockMultipartFile file = new MockMultipartFile("file", "pages.pdf", "application/pdf", createPdf(201));

        long taskId = uploadAndAwait(bankId, userId, "pdf_quota_owner", file, "pdf-quota-key");

        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM question_import_task WHERE id = ?", String.class, taskId)).isEqualTo("FAILED");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT error_summary FROM question_import_task WHERE id = ?", String.class, taskId))
                .contains("200");
        assertThat(count("question", "import_task_id = " + taskId)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT llm_call_count FROM question_import_task WHERE id = ?", Integer.class, taskId)).isZero();
    }

    /**
     * 验证终态更新失败时题目、关系和 outbox 与任务一起回滚，不产生 FAILED 但已落库的数据。
     */
    @Test
    void completionFailureRollsBackPersistedQuestions() throws Exception {
        long userId = insertUser("completion_failure_owner", "USER");
        long bankId = insertBank("Completion failure bank", userId);
        jdbcTemplate.execute("CREATE TRIGGER fail_import_completion BEFORE UPDATE ON question_import_task "
                + "FOR EACH ROW BEGIN IF NEW.status = 'SUCCESS' OR NEW.status = 'PARTIAL_SUCCESS' THEN "
                + "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'forced completion failure'; END IF; END");

        long taskId = upload(bankId, userId, "completion_failure_owner", markdown("completion.md", "终态故障"),
                "completion-key");
        assertThat(awaitTask(taskId)).isEqualTo("FAILED");

        assertThat(count("question", "import_task_id = " + taskId)).isZero();
        assertThat(count("question_bank_question", "question_bank_id = " + bankId)).isZero();
        assertThat(count("question_index_outbox", "question_id IN (SELECT id FROM question WHERE import_task_id = "
                + taskId + ")")).isZero();
        assertTaskCounts(taskId, 1, 0, 1, 1);
    }

    /**
     * 验证 DRAFT 题库激活时，既有题和新增题都会获得可见范围变化的 UPSERT 事件。
     */
    @Test
    void draftActivationWritesUpsertsForExistingQuestions() throws Exception {
        long userId = insertUser("activation_owner", "USER");
        long bankId = insertBank("Activation bank", userId);
        long existingQuestionId = insertExistingQuestion(bankId, userId, "Existing draft question");

        long taskId = uploadAndAwait(bankId, userId, "activation_owner", markdown("activate.md", "激活题库"),
                "activation-key");

        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM question_import_task WHERE id = ?", String.class, taskId)).isEqualTo("SUCCESS");
        assertThat(count("question_index_outbox", "question_id = " + existingQuestionId
                + " AND event_type = 'UPSERT'")).isEqualTo(1);
        assertThat(count("question_index_outbox", "question_id IN (SELECT id FROM question WHERE import_task_id = "
                + taskId + ") AND event_type = 'UPSERT'")).isEqualTo(1);
    }

    /**
     * 验证首次 EXTRACTING 状态写失败也进入失败闭合处理，不会永久停在 PENDING。
     */
    @Test
    void extractingStatusFailureMarksTaskFailed() throws Exception {
        long userId = insertUser("extracting_failure_owner", "USER");
        long bankId = insertBank("Extracting failure bank", userId);
        jdbcTemplate.execute("CREATE TRIGGER fail_import_extracting BEFORE UPDATE ON question_import_task "
                + "FOR EACH ROW BEGIN IF NEW.status = 'EXTRACTING' THEN "
                + "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'forced extracting failure'; END IF; END");

        long taskId = upload(bankId, userId, "extracting_failure_owner", markdown("extracting.md", "状态故障"),
                "extracting-key");

        String current = null;
        for (int i = 0; i < 40; i++) {
            current = jdbcTemplate.queryForObject(
                    "SELECT status FROM question_import_task WHERE id = ?", String.class, taskId);
            if ("FAILED".equals(current)) {
                break;
            }
            Thread.sleep(25);
        }
        assertThat(current).isEqualTo("FAILED");
    }

    /**
     * 验证同一用户以不同幂等键并发上传相同文件时，最终只有一个任务和一批题目。
     */
    @Test
    void concurrentSameFileWithDifferentKeysReturnsOneTask() throws Exception {
        long userId = insertUser("concurrent_file_owner", "USER");
        long bankId = insertBank("Concurrent file bank", userId);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            STORAGE_BARRIER.set(true);
            Future<Long> first = pool.submit(() -> upload(bankId, userId, "concurrent_file_owner",
                    markdown("same-concurrent.md", "并发相同文件"), "concurrent-file-1"));
            Future<Long> second = pool.submit(() -> upload(bankId, userId, "concurrent_file_owner",
                    markdown("same-concurrent.md", "并发相同文件"), "concurrent-file-2"));
            assertThat(storageReady.await(5, TimeUnit.SECONDS)).isTrue();
            storageRelease.countDown();

            long firstId = first.get(10, TimeUnit.SECONDS);
            long secondId = second.get(10, TimeUnit.SECONDS);
            awaitTask(firstId);
            assertThat(secondId).isEqualTo(firstId);
            assertThat(count("question_import_task", "user_id = " + userId)).isEqualTo(1);
            assertThat(count("question", "owner_id = " + userId)).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    /**
     * 验证已有每日 9 次导入时，两个并发请求最多只有一个能使用最后名额。
     */
    @Test
    void concurrentDailyQuotaCannotExceedTen() throws Exception {
        long userId = insertUser("concurrent_quota_owner", "USER");
        long bankId = insertBank("Concurrent quota bank", userId);
        for (int i = 0; i < 9; i++) {
            insertCompletedTask(userId, bankId, "old-hash-" + i, "old-key-" + i);
        }
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            STORAGE_BARRIER.set(true);
            Future<Integer> first = pool.submit(() -> uploadStatus(bankId, userId, "concurrent_quota_owner",
                    markdown("quota-a.md", "文件甲"), "quota-key-a"));
            Future<Integer> second = pool.submit(() -> uploadStatus(bankId, userId, "concurrent_quota_owner",
                    markdown("quota-b.md", "文件乙"), "quota-key-b"));
            assertThat(storageReady.await(5, TimeUnit.SECONDS)).isTrue();
            storageRelease.countDown();

            int firstStatus = first.get(10, TimeUnit.SECONDS);
            int secondStatus = second.get(10, TimeUnit.SECONDS);
            assertThat(List.of(firstStatus, secondStatus)).containsExactlyInAnyOrder(200, 429);
            awaitAllTasks();
            assertThat(count("question_import_task", "user_id = " + userId)).isEqualTo(10);
        } finally {
            pool.shutdownNow();
        }
    }

    /**
     * 验证最终导入事务与题库删除交错时，不会留下已删题库中的活动关系。
     */
    @Test
    void importAndBankDeletionCannotLeaveActiveRelation() throws Exception {
        long userId = insertUser("import_delete_owner", "USER");
        long bankId = insertBank("Import delete bank", userId);
        jdbcTemplate.update("UPDATE question_bank SET status = 'READY' WHERE id = ?", bankId);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            QUESTION_BARRIER.set(true);
            Future<Long> uploadTask = pool.submit(() -> upload(bankId, userId, "import_delete_owner",
                    markdown("delete-race.md", "删除交错"), "delete-race-key"));
            assertThat(questionReady.await(5, TimeUnit.SECONDS)).isTrue();
            long taskId = uploadTask.get(5, TimeUnit.SECONDS);
            User owner = userService.getById(userId);
            Future<?> deletion = pool.submit(() -> {
                questionBankService.deleteQuestionBank(bankId, owner);
                return null;
            });
            try {
                deletion.get(300, TimeUnit.MILLISECONDS);
            } catch (TimeoutException expectedWhenLocked) {
                // 行锁生效时删除等待导入提交，随后统一释放。
            }
            questionRelease.countDown();
            deletion.get(10, TimeUnit.SECONDS);
            awaitTask(taskId);

            assertThat(jdbcTemplate.queryForObject(
                    "SELECT deleted FROM question_bank WHERE id = ?", Integer.class, bankId)).isEqualTo(1);
            assertThat(count("question_bank_question", "question_bank_id = " + bankId)).isZero();
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT deleted FROM question WHERE import_task_id = ?", Integer.class, taskId)).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    /**
     * 插入已完成的历史任务，用于构造每日配额边界。
     *
     * @param userId 用户 ID
     * @param bankId 题库 ID
     * @param fileHash 文件哈希
     * @param key 幂等键
     */
    private void insertCompletedTask(long userId, long bankId, String fileHash, String key) {
        jdbcTemplate.update("INSERT INTO question_import_task(question_bank_id, user_id, original_filename, "
                        + "stored_file_key, file_hash, idempotency_key, status, total_count, success_count, "
                        + "failed_count, llm_call_count) VALUES (?, ?, 'old.md', ?, ?, ?, 'SUCCESS', 0, 0, 0, 0)",
                bankId, userId, "old/" + key + ".md", fileHash, key);
    }

    /**
     * 上传文件并只返回 HTTP 状态，允许配额拒绝等非 200 结果。
     *
     * @param bankId 题库 ID
     * @param userId 用户 ID
     * @param account 用户账号
     * @param file 上传文件
     * @param key 幂等键
     * @return HTTP 状态码
     */
    private int uploadStatus(long bankId, long userId, String account, MockMultipartFile file, String key)
            throws Exception {
        MvcResult result = mockMvc.perform(multipart("/api/v1/question-banks/{bankId}/imports", bankId)
                        .file(file)
                        .header("Idempotency-Key", key)
                        .header("Authorization", bearer(userId, account, "USER")))
                .andReturn();
        return result.getResponse().getStatus();
    }

    /**
     * 等待当前全部导入任务进入终态。
     */
    private void awaitAllTasks() throws Exception {
        List<Long> ids = jdbcTemplate.queryForList("SELECT id FROM question_import_task", Long.class);
        for (Long id : ids) {
            awaitTask(id);
        }
    }

    /**
     * 插入题库内既有手工题目及关系。
     *
     * @param bankId 题库 ID
     * @param userId 用户 ID
     * @param title 题目标题
     * @return 题目 ID
     */
    private long insertExistingQuestion(long bankId, long userId, String title) {
        jdbcTemplate.update("INSERT INTO question(title, content, answer, question_type, difficulty, owner_type, "
                        + "owner_id, content_hash, source_type, created_by) VALUES (?, ?, '既有参考答案', 'BASIC', "
                        + "'MEDIUM', 'USER', ?, ?, 'ADMIN', ?)",
                title, title + " content", userId, "a".repeat(64), userId);
        Long questionId = jdbcTemplate.queryForObject("SELECT id FROM question WHERE title = ?", Long.class, title);
        jdbcTemplate.update("INSERT INTO question_bank_question(question_bank_id, question_id) VALUES (?, ?)",
                bankId, questionId);
        return questionId;
    }

    /**
     * 上传并等待终态。
     *
     * @param bankId 题库 ID
     * @param userId 用户 ID
     * @param account 用户账号
     * @param file 上传文件
     * @param key 幂等键
     * @return 任务 ID
     */
    private long uploadAndAwait(long bankId, long userId, String account, MockMultipartFile file, String key)
            throws Exception {
        long taskId = upload(bankId, userId, account, file, key);
        awaitTask(taskId);
        return taskId;
    }

    /**
     * 调用上传接口并返回任务 ID。
     *
     * @param bankId 题库 ID
     * @param userId 用户 ID
     * @param account 用户账号
     * @param file 上传文件
     * @param key 幂等键
     * @return 任务 ID
     */
    private long upload(long bankId, long userId, String account, MockMultipartFile file, String key) throws Exception {
        MvcResult result = mockMvc.perform(multipart("/api/v1/question-banks/{bankId}/imports", bankId)
                        .file(file)
                        .header("Idempotency-Key", key)
                        .header("Authorization", bearer(userId, account, "USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").isNumber())
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.path("data").path("id").asLong();
    }

    /**
     * 条件等待任务进入终态，避免固定长时间休眠。
     *
     * @param taskId 任务 ID
     * @return 最终状态
     */
    private String awaitTask(long taskId) throws Exception {
        for (int i = 0; i < 200; i++) {
            String current = jdbcTemplate.queryForObject(
                    "SELECT status FROM question_import_task WHERE id = ?", String.class, taskId);
            if (List.of("SUCCESS", "PARTIAL_SUCCESS", "FAILED").contains(current)) {
                return current;
            }
            Thread.sleep(25);
        }
        throw new AssertionError("导入任务未在预期时间内结束: " + taskId);
    }

    /**
     * 断言任务计数与模型调用次数。
     *
     * @param taskId 任务 ID
     * @param total 总数
     * @param success 成功数
     * @param failed 失败数
     * @param llmCalls 模型调用次数
     */
    private void assertTaskCounts(long taskId, int total, int success, int failed, int llmCalls) {
        assertThat(jdbcTemplate.queryForMap("SELECT total_count, success_count, failed_count, llm_call_count "
                        + "FROM question_import_task WHERE id = ?", taskId))
                .containsEntry("total_count", total)
                .containsEntry("success_count", success)
                .containsEntry("failed_count", failed)
                .containsEntry("llm_call_count", llmCalls);
    }

    /**
     * 设置固定模型文本响应。
     *
     * @param text 模型输出文本
     */
    private void stubModel(String text) {
        when(chatModel.call(any(Prompt.class))).thenAnswer(invocation -> {
            ChatResponse response = mock(ChatResponse.class);
            Generation generation = mock(Generation.class);
            AssistantMessage message = mock(AssistantMessage.class);
            when(response.getResult()).thenReturn(generation);
            when(generation.getOutput()).thenReturn(message);
            when(message.getText()).thenReturn(text);
            return response;
        });
    }

    /**
     * 创建 Markdown 测试文件。
     *
     * @param filename 文件名
     * @param content 文本内容
     * @return 上传文件
     */
    private MockMultipartFile markdown(String filename, String content) {
        return new MockMultipartFile("file", filename, "text/markdown", content.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 创建带文本的 DOCX 文件。
     *
     * @return DOCX 字节
     * @throws Exception 文档生成失败时抛出
     */
    private byte[] createDocx() throws Exception {
        try (XWPFDocument document = new XWPFDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            document.createParagraph().createRun().setText("Java interview question bank");
            document.write(output);
            return output.toByteArray();
        }
    }

    /**
     * 创建指定页数的 PDF，第一页包含可提取文本。
     *
     * @param pages 页数
     * @return PDF 字节
     * @throws Exception PDF 生成失败时抛出
     */
    private byte[] createPdf(int pages) throws Exception {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            for (int i = 0; i < pages; i++) {
                PDPage page = new PDPage();
                document.addPage(page);
                if (i == 0) {
                    try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                        stream.beginText();
                        stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                        stream.newLineAtOffset(50, 700);
                        stream.showText("Java interview question bank");
                        stream.endText();
                    }
                }
            }
            document.save(output);
            return output.toByteArray();
        }
    }

    /**
     * 清理题库及导入测试数据。
     */
    private void cleanDatabase() {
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
     * 插入测试用户。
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
     * 插入个人 DRAFT 题库。
     *
     * @param title 题库标题
     * @param ownerId 所有者 ID
     * @return 题库 ID
     */
    private long insertBank(String title, long ownerId) {
        jdbcTemplate.update("INSERT INTO question_bank(title, owner_type, owner_id, visibility, status, created_by) "
                + "VALUES (?, 'USER', ?, 'PRIVATE', 'DRAFT', ?)", title, ownerId, ownerId);
        return jdbcTemplate.queryForObject("SELECT id FROM question_bank WHERE title = ?", Long.class, title);
    }

    /**
     * 查询满足固定测试条件的记录数。
     *
     * @param table 表名
     * @param condition 固定条件
     * @return 记录数
     */
    private int count(String table, String condition) {
        assertThat(table).isIn("question", "question_bank_question", "question_index_outbox", "question_import_task");
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE " + condition, Integer.class);
    }

    /**
     * 生成 Bearer 请求头。
     *
     * @param userId 用户 ID
     * @param account 用户账号
     * @param role 用户角色
     * @return 请求头值
     */
    private String bearer(long userId, String account, String role) {
        return "Bearer " + jwtService.generateToken(new UserPrincipal(userId, account, role));
    }

    /**
     * 并发测试切面，只在指定用例武装时控制存储和题目插入交错。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Aspect
    static class ImportBarrierAspect {

        /**
         * 暂停两个并发文件存储调用，使双方都能完成存储前的旧状态检查。
         *
         * @param joinPoint 原方法调用
         * @return 原方法结果
         * @throws Throwable 原方法或闩锁异常
         */
        @Around("execution(* com.interviewstar.platform.service.questions.importer.ObjectStorage.store(..))")
        Object pauseStore(ProceedingJoinPoint joinPoint) throws Throwable {
            if (STORAGE_BARRIER.get()) {
                storageReady.countDown();
                if (!storageRelease.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("等待释放文件存储超时");
                }
            }
            return joinPoint.proceed();
        }

        /**
         * 暂停最终题目插入，使题库删除可以与最终导入事务受控交错。
         *
         * @param joinPoint 原方法调用
         * @return 原方法结果
         * @throws Throwable 原方法或闩锁异常
         */
        @Around("execution(* com.interviewstar.platform.mapper.questions.QuestionMapper.insert(..))")
        Object pauseQuestionInsert(ProceedingJoinPoint joinPoint) throws Throwable {
            if (QUESTION_BARRIER.get()) {
                questionReady.countDown();
                if (!questionRelease.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("等待释放题目插入超时");
                }
            }
            return joinPoint.proceed();
        }
    }
}
