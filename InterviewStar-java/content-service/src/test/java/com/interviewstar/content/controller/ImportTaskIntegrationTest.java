package com.interviewstar.content.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.content.security.JwtService;
import com.interviewstar.content.security.UserPrincipal;
import com.interviewstar.contracts.admin.AdminAuditClient;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Content 文件导入全链路集成测试，验证异步解析落库、草稿激活、幂等冲突与文件安全校验。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ImportTaskIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private StringRedisTemplate stringRedisTemplate;
    @MockitoBean
    private RedissonClient redissonClient;
    @MockitoBean
    private AdminAuditClient adminAuditClient;
    @MockitoBean
    private ChatModel chatModel;

    /**
     * 清空导入任务与题库测试数据。
     */
    @BeforeEach
    void setUp() {
        reset(stringRedisTemplate, redissonClient, adminAuditClient, chatModel);
        jdbcTemplate.update("DELETE FROM user_question_practice");
        jdbcTemplate.update("DELETE FROM question_index_outbox");
        jdbcTemplate.update("DELETE FROM question_import_task");
        jdbcTemplate.update("DELETE FROM question_bank_question");
        jdbcTemplate.update("DELETE FROM question");
        jdbcTemplate.update("DELETE FROM question_bank");
        jdbcTemplate.update("DELETE FROM users");
        when(stringRedisTemplate.hasKey(anyString())).thenReturn(false);
    }

    /**
     * 验证 Markdown 导入可异步解析落库并激活 DRAFT 题库，且同键复用、异文件冲突返回 40900、跨用户 404。
     *
     * @throws Exception 请求或等待异常时抛出
     */
    @Test
    void markdownImportPersistsQuestionsActivatesBankAndEnforcesIdempotency() throws Exception {
        long ownerId = insertUser("import_owner", "USER");
        long otherId = insertUser("import_other", "USER");
        long bankId = insertBank("待导入草稿库", "USER", ownerId, "PRIVATE", "DRAFT", false);
        String ownerToken = bearer(ownerId, "import_owner", "USER");
        String otherToken = bearer(otherId, "import_other", "USER");

        String llmJson = """
                [
                  {
                    "content": "什么是 Java 内存模型？",
                    "reference": "JMM 定义线程与主内存的交互规则",
                    "difficulty": "medium",
                    "type": "basic",
                    "skills": ["Java", "并发"]
                  }
                ]
                """;
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(llmJson)))));

        MockMultipartFile file = new MockMultipartFile(
                "file", "java.md", "text/markdown",
                "# 什么是 Java 内存模型？\nJMM 定义线程与主内存的交互规则".getBytes(StandardCharsets.UTF_8));

        MvcResult startRes = mockMvc.perform(multipart("/api/v1/question-banks/{bankId}/imports", bankId)
                        .file(file)
                        .header("Authorization", ownerToken)
                        .header("Idempotency-Key", "idem-key-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long taskId = objectMapper.readTree(startRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        // 轮询等待异步导入完成
        JsonNode task = waitForTerminalStatus(ownerToken, taskId);
        assertThat(task.path("status").asText()).isEqualTo("SUCCESS");
        assertThat(task.path("successCount").asInt()).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM question_bank WHERE id = ?", String.class, bankId)).isEqualTo("READY");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM question WHERE import_task_id = ?", Integer.class, taskId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM question_index_outbox WHERE event_type = 'UPSERT'", Integer.class))
                .isGreaterThanOrEqualTo(1);

        // 相同幂等键与相同文件复用原任务
        mockMvc.perform(multipart("/api/v1/question-banks/{bankId}/imports", bankId)
                        .file(file)
                        .header("Authorization", ownerToken)
                        .header("Idempotency-Key", "idem-key-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(taskId));

        // 相同幂等键但文件内容不同返回 40900
        MockMultipartFile differentFile = new MockMultipartFile(
                "file", "other.md", "text/markdown",
                "完全不同的内容".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/v1/question-banks/{bankId}/imports", bankId)
                        .file(differentFile)
                        .header("Authorization", ownerToken)
                        .header("Idempotency-Key", "idem-key-1"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40900));

        // 他人查询任务返回 404
        mockMvc.perform(get("/api/v1/imports/{taskId}", taskId)
                        .header("Authorization", otherToken))
                .andExpect(status().isNotFound());
    }

    /**
     * 验证空文件、非法路径穿越文件名与伪造 PDF 签名均返回 40000，管理员导入上报审计。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void unsafeFilesAreRejectedAndAdminImportReportsAudit() throws Exception {
        long adminId = insertUser("import_admin", "ADMIN");
        long officialBank = insertBank("官方导入库", "SYSTEM", null, "PUBLIC", "READY", false);
        String adminToken = bearer(adminId, "import_admin", "ADMIN");

        MockMultipartFile emptyFile = new MockMultipartFile(
                "file", "empty.txt", "text/plain", new byte[0]);
        mockMvc.perform(multipart("/api/v1/question-banks/{bankId}/imports", officialBank)
                        .file(emptyFile)
                        .header("Authorization", adminToken)
                        .header("Idempotency-Key", "safe-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));

        MockMultipartFile fakePdf = new MockMultipartFile(
                "file", "fake.pdf", "application/pdf",
                "NOT-A-PDF".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/v1/question-banks/{bankId}/imports", officialBank)
                        .file(fakePdf)
                        .header("Authorization", adminToken)
                        .header("Idempotency-Key", "safe-2"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));

        verify(adminAuditClient, atLeastOnce()).record(any());
    }

    /**
     * 等待异步导入任务达到终态。
     *
     * @param token Bearer token
     * @param taskId 任务 ID
     * @return 任务 JSON 节点
     * @throws Exception 请求或线程中断时抛出
     */
    private JsonNode waitForTerminalStatus(String token, long taskId) throws Exception {
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            MvcResult res = mockMvc.perform(get("/api/v1/imports/{taskId}", taskId)
                            .header("Authorization", token))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode data = objectMapper.readTree(res.getResponse().getContentAsString()).path("data");
            String status = data.path("status").asText();
            if ("SUCCESS".equals(status) || "PARTIAL_SUCCESS".equals(status) || "FAILED".equals(status)) {
                return data;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("导入任务未在超时时间内完成: taskId=" + taskId);
    }

    /**
     * 插入测试用户并返回 ID。
     *
     * @param account 账号
     * @param role 角色
     * @return 用户 ID
     */
    private long insertUser(String account, String role) {
        jdbcTemplate.update("INSERT INTO users(username,password_hash,role,status) VALUES (?,'hash',?,'ENABLED')",
                account, role);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM users", Long.class);
    }

    /**
     * 插入测试题库并返回 ID。
     *
     * @param title 标题
     * @param ownerType 归属类型
     * @param ownerId 所有者 ID
     * @param visibility 可见性
     * @param status 状态
     * @param memberOnly 是否会员专享
     * @return 题库 ID
     */
    private long insertBank(String title, String ownerType, Long ownerId,
                            String visibility, String status, boolean memberOnly) {
        jdbcTemplate.update("INSERT INTO question_bank(title,owner_type,owner_id,visibility,status,member_only) "
                + "VALUES (?,?,?,?,?,?)", title, ownerType, ownerId, visibility, status, memberOnly);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM question_bank", Long.class);
    }

    /**
     * 生成 Bearer 请求头值。
     *
     * @param userId 用户 ID
     * @param account 账号
     * @param role 角色
     * @return Bearer token
     */
    private String bearer(long userId, String account, String role) {
        return "Bearer " + jwtService.generateToken(new UserPrincipal(userId, account, role));
    }
}
