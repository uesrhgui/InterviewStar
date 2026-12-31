package com.interviewstar.identity.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.interviewstar.contracts.admin.AdminAuditClient;
import com.interviewstar.identity.security.JwtService;
import com.interviewstar.identity.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 用户求职冲刺目标接口集成测试，验证默认值零脏写、幂等创建更新、日期置空、跨用户隔离与参数校验。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UserStudyGoalIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private StringRedisTemplate stringRedisTemplate;

    @MockitoBean
    private AdminAuditClient adminAuditClient;

    /**
     * 清理测试表并重置 Redis 黑名单替身。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @BeforeEach
    void setUp() {
        reset(stringRedisTemplate, adminAuditClient);
        when(stringRedisTemplate.hasKey(anyString())).thenReturn(false);
        jdbcTemplate.update("DELETE FROM user_study_goal");
        jdbcTemplate.update("DELETE FROM interview_quota_reservation");
        jdbcTemplate.update("DELETE FROM membership_renewal_log");
        jdbcTemplate.update("DELETE FROM interview_quota_usage");
        jdbcTemplate.update("DELETE FROM users");
    }

    /**
     * 验证未配置用户返回默认推荐值且不写库，保存与更新幂等生效并与其他用户完全隔离。
     *
     * @throws Exception 请求执行失败时抛出
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Test
    void studyGoalSupportsDefaultReadUpsertDateClearAndUserIsolation() throws Exception {
        long ownerId = insertUser("goal_owner");
        long strangerId = insertUser("goal_stranger");
        String ownerToken = bearer(ownerId, "goal_owner");
        String strangerToken = bearer(strangerId, "goal_stranger");

        mockMvc.perform(get("/api/v1/user/study-goal"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        mockMvc.perform(get("/api/v1/user/study-goal")
                        .header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.configured").value(false))
                .andExpect(jsonPath("$.data.targetRole").value("Java / AI 后端工程师"))
                .andExpect(jsonPath("$.data.dailyGoal").value(5))
                .andExpect(jsonPath("$.data.targetDate").isEmpty());
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM user_study_goal", Integer.class))
                .isZero();

        mockMvc.perform(put("/api/v1/user/study-goal")
                        .header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "targetRole": "  Java 微服务架构师  ",
                                  "targetDate": "2027-03-20",
                                  "dailyGoal": 8
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.configured").value(true))
                .andExpect(jsonPath("$.data.targetRole").value("Java 微服务架构师"))
                .andExpect(jsonPath("$.data.targetDate").value("2027-03-20"))
                .andExpect(jsonPath("$.data.dailyGoal").value(8))
                .andExpect(jsonPath("$.data.updatedAt").isNotEmpty());

        mockMvc.perform(put("/api/v1/user/study-goal")
                        .header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "targetRole": "AI Agent 后端研发",
                                  "targetDate": null,
                                  "dailyGoal": 12
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.configured").value(true))
                .andExpect(jsonPath("$.data.targetRole").value("AI Agent 后端研发"))
                .andExpect(jsonPath("$.data.targetDate").isEmpty())
                .andExpect(jsonPath("$.data.dailyGoal").value(12));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user_study_goal WHERE user_id = ?", Integer.class, ownerId))
                .isEqualTo(1);

        mockMvc.perform(get("/api/v1/user/study-goal")
                        .header("Authorization", strangerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.configured").value(false));
    }

    /**
     * 验证空白岗位或越界每日刷题目标被参数校验拦截返回 40000。
     *
     * @throws Exception 请求执行失败时抛出
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Test
    void invalidStudyGoalParametersAreRejected() throws Exception {
        long userId = insertUser("goal_validator");
        String token = bearer(userId, "goal_validator");

        mockMvc.perform(put("/api/v1/user/study-goal")
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetRole\":\"   \",\"dailyGoal\":5}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));

        mockMvc.perform(put("/api/v1/user/study-goal")
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetRole\":\"Java后端\",\"dailyGoal\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));

        mockMvc.perform(put("/api/v1/user/study-goal")
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetRole\":\"Java后端\",\"dailyGoal\":101}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));
    }

    /**
     * 插入启用状态的普通测试用户。
     *
     * @param account 登录账号
     * @return 用户主键 ID
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private long insertUser(String account) {
        jdbcTemplate.update(
                "INSERT INTO users(username,password_hash,role,status) VALUES (?, 'hash', 'USER', 'ENABLED')",
                account);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM users", Long.class);
    }

    /**
     * 生成测试 Bearer 令牌。
     *
     * @param userId 用户 ID
     * @param account 登录账号
     * @return Authorization 请求头值
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private String bearer(long userId, String account) {
        return "Bearer " + jwtService.generateToken(new UserPrincipal(userId, account, "USER"));
    }
}
