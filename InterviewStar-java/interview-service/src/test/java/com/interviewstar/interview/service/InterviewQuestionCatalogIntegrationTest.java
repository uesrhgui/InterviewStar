package com.interviewstar.interview.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.interviewstar.contracts.rag.RagQuestionClient;
import com.interviewstar.contracts.rag.RagRetrievalRequest;
import com.interviewstar.contracts.rag.RetrievedQuestionDTO;
import com.interviewstar.interview.common.exception.BusinessException;
import com.interviewstar.interview.common.exception.ErrorCode;
import com.interviewstar.interview.model.dto.questions.QuestionDTO;
import com.interviewstar.interview.model.entity.questions.QuestionBank;
import com.interviewstar.interview.service.questions.InterviewQuestionCatalog;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 面试题目目录集成测试，验证 RAG 契约调用、最终权限复核和会员题库边界。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@SpringBootTest
@ActiveProfiles("test")
class InterviewQuestionCatalogIntegrationTest {

    @Autowired
    private InterviewQuestionCatalog questionCatalog;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private RagQuestionClient ragQuestionClient;

    private long userId;
    private long otherUserId;
    private long memberId;
    private long publicFreeBankId;
    private long publicMemberBankId;
    private long ownPrivateBankId;
    private long systemFreeQuestionId;
    private long systemMemberQuestionId;
    private long questionLevelMemberOnlyId;
    private long ownPrivateQuestionId;
    private long otherPrivateQuestionId;

    /**
     * 创建用户、题库、题目和关系事实，覆盖免费、会员、私有、禁用与题目级会员边界。
     */
    @BeforeEach
    void setUp() {
        reset(ragQuestionClient);
        cleanDatabase();
        userId = insertUser("catalog_user", "USER", null);
        otherUserId = insertUser("catalog_other", "USER", null);
        memberId = insertUser("catalog_member", "USER", LocalDateTime.now().plusDays(10));

        publicFreeBankId = insertBank("官方免费", "SYSTEM", null, "PUBLIC", "READY", false);
        publicMemberBankId = insertBank("官方会员", "SYSTEM", null, "PUBLIC", "READY", true);
        long otherPrivateBankId = insertBank("他人私有", "USER", otherUserId, "PRIVATE", "READY", false);
        ownPrivateBankId = insertBank("本人私有", "USER", userId, "PRIVATE", "READY", false);
        long disabledOwnBankId = insertBank("禁用私有", "USER", userId, "PRIVATE", "DISABLED", false);

        systemFreeQuestionId = insertQuestion("官方免费题", "SYSTEM", null, false, "[\"Java\",\"并发\"]");
        systemMemberQuestionId = insertQuestion("会员题库题", "SYSTEM", null, false, "[\"JVM\"]");
        questionLevelMemberOnlyId = insertQuestion("会员题目", "SYSTEM", null, true, "[\"Redis\"]");
        ownPrivateQuestionId = insertQuestion("本人私有题", "USER", userId, false, "[\"Spring\"]");
        otherPrivateQuestionId = insertQuestion("他人私有题", "USER", otherUserId, false, "[\"MySQL\"]");

        insertRelation(publicFreeBankId, systemFreeQuestionId);
        insertRelation(publicMemberBankId, systemMemberQuestionId);
        insertRelation(publicFreeBankId, questionLevelMemberOnlyId);
        insertRelation(ownPrivateBankId, ownPrivateQuestionId);
        insertRelation(otherPrivateBankId, otherPrivateQuestionId);
    }

    /**
     * 验证 RAG 返回顺序被保留，非会员只获得免费官方题和本人题，越权候选被 SQL 再次过滤。
     */
    @Test
    void nonMemberReceivesOnlyFreeOfficialAndOwnQuestionsInRagOrder() {
        when(ragQuestionClient.retrieve(any())).thenReturn(List.of(
                new RetrievedQuestionDTO(otherPrivateQuestionId, 0.9, "hybrid"),
                new RetrievedQuestionDTO(systemMemberQuestionId, 0.8, "hybrid"),
                new RetrievedQuestionDTO(systemFreeQuestionId, 0.7, "bm25"),
                new RetrievedQuestionDTO(questionLevelMemberOnlyId, 0.6, "milvus"),
                new RetrievedQuestionDTO(ownPrivateQuestionId, 0.5, "bm25")));

        List<QuestionDTO> result = questionCatalog.retrieve(userId, List.of(), "Java 并发", 10);

        assertThat(result).extracting(QuestionDTO::getId)
                .containsExactly(systemFreeQuestionId, ownPrivateQuestionId);
        QuestionDTO official = result.get(0);
        assertThat(official.getContent()).isEqualTo("官方免费题");
        assertThat(official.getAnswer()).isEqualTo("官方免费题参考答案");
        assertThat(official.getTags()).containsExactly("Java", "并发");
        assertThat(official.getSkills()).containsExactly("JVM", "并发");
        assertThat(official.getBankIds()).containsExactly(publicFreeBankId);
        assertThat(result.get(1).getOwnerId()).isEqualTo(userId);

        ArgumentCaptor<RagRetrievalRequest> requestCaptor = ArgumentCaptor.forClass(RagRetrievalRequest.class);
        verify(ragQuestionClient).retrieve(requestCaptor.capture());
        assertThat(requestCaptor.getValue()).isEqualTo(new RagRetrievalRequest(userId, List.of(), "Java 并发", 10));
    }

    /**
     * 验证有效会员可读取会员题库和会员题，指定题库范围只能收窄结果。
     */
    @Test
    void memberReceivesMemberQuestionsAndRequestedBanksNarrowResults() {
        when(ragQuestionClient.retrieve(any())).thenReturn(List.of(
                new RetrievedQuestionDTO(systemFreeQuestionId, 0.9, "hybrid"),
                new RetrievedQuestionDTO(systemMemberQuestionId, 0.8, "hybrid"),
                new RetrievedQuestionDTO(questionLevelMemberOnlyId, 0.7, "bm25")));

        List<QuestionDTO> narrowed = questionCatalog.retrieve(
                memberId, List.of(publicMemberBankId), "JVM", 10);

        assertThat(narrowed).extracting(QuestionDTO::getId).containsExactly(systemMemberQuestionId);

        List<QuestionDTO> all = questionCatalog.retrieve(memberId, List.of(), "Java", 10);
        assertThat(all).extracting(QuestionDTO::getId)
                .containsExactly(systemFreeQuestionId, systemMemberQuestionId, questionLevelMemberOnlyId);
    }

    /**
     * 验证可检索题库排除禁用题库、他人私有题库和普通用户不可见的会员题库。
     */
    @Test
    void listIndexableBanksRespectsMembershipOwnershipAndStatus() {
        List<Long> nonMemberBanks = questionCatalog.listIndexableBanks(userId).stream()
                .map(QuestionBank::getId).toList();
        List<Long> memberBanks = questionCatalog.listIndexableBanks(memberId).stream()
                .map(QuestionBank::getId).toList();

        assertThat(nonMemberBanks).containsExactlyInAnyOrder(publicFreeBankId, ownPrivateBankId);
        assertThat(memberBanks).containsExactlyInAnyOrder(publicFreeBankId, publicMemberBankId);
    }

    /**
     * 验证 RAG 调用异常直接向上传播，由面试编排器统一执行降级。
     */
    @Test
    void ragFailurePropagatesToOrchestratorForExplicitFallback() {
        when(ragQuestionClient.retrieve(any()))
                .thenThrow(new BusinessException(ErrorCode.OPERATION_ERROR, "RAG检索不可用"));

        assertThatThrownBy(() -> questionCatalog.retrieve(userId, List.of(), "Java", 10))
                .isInstanceOf(BusinessException.class)
                .hasMessage("RAG检索不可用");
    }

    /**
     * 插入用户。
     *
     * @param account 账号
     * @param role 角色
     * @param memberExpireAt 会员到期时间
     * @return 用户 ID
     */
    private long insertUser(String account, String role, LocalDateTime memberExpireAt) {
        jdbcTemplate.update("INSERT INTO users(username,password_hash,role,status,member_expire_at) "
                + "VALUES (?, 'hash', ?, 'ENABLED', ?)", account, role, memberExpireAt);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM users", Long.class);
    }

    /**
     * 插入题库。
     *
     * @param title 标题
     * @param ownerType 归属类型
     * @param ownerId 所有者
     * @param visibility 可见性
     * @param status 状态
     * @param memberOnly 是否会员题库
     * @return 题库 ID
     */
    private long insertBank(String title, String ownerType, Long ownerId,
                            String visibility, String status, boolean memberOnly) {
        jdbcTemplate.update("INSERT INTO question_bank(title,owner_type,owner_id,visibility,status,member_only) "
                + "VALUES (?, ?, ?, ?, ?, ?)", title, ownerType, ownerId, visibility, status, memberOnly);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM question_bank", Long.class);
    }

    /**
     * 插入题目。
     *
     * @param content 题目内容
     * @param ownerType 归属类型
     * @param ownerId 所有者
     * @param memberOnly 是否会员题目
     * @param tagsJson 标签 JSON
     * @return 题目 ID
     */
    private long insertQuestion(String content, String ownerType, Long ownerId,
                                boolean memberOnly, String tagsJson) {
        jdbcTemplate.update("INSERT INTO question(title,content,answer,tags_json,skills_json,question_type,"
                        + "difficulty,member_only,owner_type,owner_id,content_hash) "
                        + "VALUES (?, ?, ?, ?, '[\"JVM\",\"并发\"]', 'BASIC', 'MEDIUM', ?, ?, ?, 'hash')",
                content, content, content + "参考答案", tagsJson, memberOnly, ownerType, ownerId);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM question", Long.class);
    }

    /**
     * 插入题库题目关系。
     *
     * @param bankId 题库 ID
     * @param questionId 题目 ID
     */
    private void insertRelation(long bankId, long questionId) {
        jdbcTemplate.update("INSERT INTO question_bank_question(question_bank_id,question_id) VALUES (?, ?)",
                bankId, questionId);
    }

    /**
     * 清理全部测试表。
     */
    private void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM interview_quota_usage");
        jdbcTemplate.update("DELETE FROM user_weak_point");
        jdbcTemplate.update("DELETE FROM interview_question");
        jdbcTemplate.update("DELETE FROM interview_report");
        jdbcTemplate.update("DELETE FROM interview_session");
        jdbcTemplate.update("DELETE FROM question_bank_question");
        jdbcTemplate.update("DELETE FROM question");
        jdbcTemplate.update("DELETE FROM question_bank");
        jdbcTemplate.update("DELETE FROM users");
    }
}
