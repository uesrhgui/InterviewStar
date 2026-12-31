package com.interviewstar.content.service.practice.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.content.common.exception.BusinessException;
import com.interviewstar.content.common.exception.ErrorCode;
import com.interviewstar.content.mapper.practice.UserQuestionPracticeMapper;
import com.interviewstar.content.mapper.questions.QuestionBankMapper;
import com.interviewstar.content.mapper.questions.QuestionBankQuestionMapper;
import com.interviewstar.content.mapper.questions.QuestionMapper;
import com.interviewstar.content.model.dto.practice.QuestionPracticeUpdateRequest;
import com.interviewstar.content.model.entity.practice.PracticeCollectionRow;
import com.interviewstar.content.model.entity.practice.UserQuestionPractice;
import com.interviewstar.content.model.entity.questions.Question;
import com.interviewstar.content.model.entity.questions.QuestionBank;
import com.interviewstar.content.model.entity.questions.QuestionBankQuestion;
import com.interviewstar.content.model.entity.users.User;
import com.interviewstar.content.model.vo.practice.PracticeCollectionItemVO;
import com.interviewstar.content.model.vo.practice.PracticeSummaryVO;
import com.interviewstar.content.model.vo.practice.QuestionPracticeDetailVO;
import com.interviewstar.content.model.vo.practice.QuestionPracticeStateVO;
import com.interviewstar.content.service.practice.QuestionPracticeService;
import com.interviewstar.content.service.users.ContentUserService;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用户刷题状态、收藏夹、错题本与个人笔记服务实现，严格遵循题目可见性与会员 40301 权限边界。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class QuestionPracticeServiceImpl implements QuestionPracticeService {

    private static final String OWNER_SYSTEM = "SYSTEM";
    private static final String OWNER_USER = "USER";
    private static final String VISIBILITY_PUBLIC = "PUBLIC";
    private static final String STATUS_READY = "READY";
    private static final String MASTERY_UNSEEN = "UNSEEN";
    private static final Set<String> ALLOWED_MASTERY =
            Set.of(MASTERY_UNSEEN, "MASTERED", "FUZZY", "REVIEW");
    private static final int MAX_BATCH_IDS = 200;
    private static final int MAX_PAGE_SIZE = 50;
    private static final int MAX_NOTE_LENGTH = 20000;

    private final UserQuestionPracticeMapper practiceMapper;
    private final QuestionMapper questionMapper;
    private final QuestionBankMapper questionBankMapper;
    private final QuestionBankQuestionMapper relationMapper;
    private final ContentUserService contentUserService;
    private final ObjectMapper objectMapper;

    /**
     * 查询当前登录用户在所有可见且未删除题目上的刷题统计汇总。
     *
     * @param loginUser 当前登录用户
     * @return 全局刷题统计视图
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Override
    public PracticeSummaryVO getSummary(User loginUser) {
        requireLogin(loginUser);
        PracticeSummaryVO summary = practiceMapper.selectVisibleSummary(
                loginUser.getId(), contentUserService.isAdmin(loginUser));
        if (summary == null) {
            return new PracticeSummaryVO();
        }
        summary.setMasteredCount(defaultZero(summary.getMasteredCount()));
        summary.setFuzzyCount(defaultZero(summary.getFuzzyCount()));
        summary.setReviewCount(defaultZero(summary.getReviewCount()));
        summary.setFavoriteCount(defaultZero(summary.getFavoriteCount()));
        summary.setMistakeCount(defaultZero(summary.getMistakeCount()));
        summary.setNoteCount(defaultZero(summary.getNoteCount()));
        return summary;
    }

    /**
     * 批量查询当前登录用户在指定题目 ID 列表上的状态摘要。
     *
     * @param loginUser 当前登录用户
     * @param questionIds 题目 ID 列表
     * @return 状态摘要列表
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Override
    public List<QuestionPracticeStateVO> queryStates(User loginUser, List<Long> questionIds) {
        requireLogin(loginUser);
        if (questionIds == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "题目 ID 列表不能为空");
        }
        if (questionIds.size() > MAX_BATCH_IDS) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "单次最多查询 200 道题目的刷题状态");
        }
        List<Long> validIds = questionIds.stream()
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        if (validIds.isEmpty()) {
            return List.of();
        }
        List<UserQuestionPractice> rows = practiceMapper.selectVisibleByQuestionIds(
                loginUser.getId(), contentUserService.isAdmin(loginUser), validIds);
        return rows.stream().map(this::toStateVO).toList();
    }

    /**
     * 查询当前登录用户对单道可见题目的完整练习状态与笔记；他人私有题或不可见题统一返回 404。
     *
     * @param loginUser 当前登录用户
     * @param questionId 题目 ID
     * @return 单题练习详情视图
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Override
    public QuestionPracticeDetailVO getQuestionPractice(User loginUser, Long questionId) {
        requireLogin(loginUser);
        Question question = requireQuestionVisible(questionId, loginUser);
        UserQuestionPractice row = practiceMapper.selectOne(new QueryWrapper<UserQuestionPractice>()
                .eq("user_id", loginUser.getId())
                .eq("question_id", question.getId()));
        if (row == null) {
            QuestionPracticeDetailVO empty = new QuestionPracticeDetailVO();
            empty.setQuestionId(question.getId());
            empty.setFavorited(false);
            empty.setMistake(false);
            empty.setMastery(MASTERY_UNSEEN);
            empty.setHasNote(false);
            empty.setNoteContent("");
            empty.setUpdatedAt(null);
            return empty;
        }
        return toDetailVO(row);
    }

    /**
     * 幂等部分更新当前登录用户在单道可见题目上的状态；非会员对未解锁 VIP 题写入笔记返回 40301。
     *
     * @param loginUser 当前登录用户
     * @param questionId 题目 ID
     * @param request 部分更新请求
     * @return 更新后的单题练习详情视图
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public QuestionPracticeDetailVO updateQuestionPractice(
            User loginUser, Long questionId, QuestionPracticeUpdateRequest request) {
        requireLogin(loginUser);
        if (request == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "更新参数不能为空");
        }
        Question question = requireQuestionVisible(questionId, loginUser);

        String normalizedMastery = null;
        if (request.getMastery() != null && !request.getMastery().isBlank()) {
            normalizedMastery = request.getMastery().trim().toUpperCase(Locale.ROOT);
            if (!ALLOWED_MASTERY.contains(normalizedMastery)) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "不支持的掌握度状态");
            }
        }

        if (request.getNoteContent() != null) {
            if (request.getNoteContent().length() > MAX_NOTE_LENGTH) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "个人刷题笔记不能超过 20000 个字符");
            }
            if (!request.getNoteContent().isBlank() && !isQuestionAccessible(question, loginUser)) {
                throw new BusinessException(ErrorCode.MEMBERSHIP_REQUIRED);
            }
        }

        UserQuestionPractice existing = practiceMapper.selectOne(new QueryWrapper<UserQuestionPractice>()
                .eq("user_id", loginUser.getId())
                .eq("question_id", question.getId()));
        LocalDateTime now = LocalDateTime.now();

        int nextFavorited = request.getFavorited() != null
                ? (request.getFavorited() ? 1 : 0)
                : (existing != null && existing.getFavorited() != null ? existing.getFavorited() : 0);
        int nextMistake = request.getMistake() != null
                ? (request.getMistake() ? 1 : 0)
                : (existing != null && existing.getMistake() != null ? existing.getMistake() : 0);
        String nextMastery = normalizedMastery != null
                ? normalizedMastery
                : (existing != null && existing.getMastery() != null ? existing.getMastery() : MASTERY_UNSEEN);
        String nextNote = request.getNoteContent() != null
                ? normalizeNote(request.getNoteContent())
                : (existing != null ? existing.getNoteContent() : null);

        if (existing == null) {
            UserQuestionPractice created = new UserQuestionPractice();
            created.setUserId(loginUser.getId());
            created.setQuestionId(question.getId());
            created.setFavorited(nextFavorited);
            created.setMistake(nextMistake);
            created.setMastery(nextMastery);
            created.setNoteContent(nextNote);
            created.setLastPracticedAt(now);
            created.setCreatedAt(now);
            created.setUpdatedAt(now);
            try {
                practiceMapper.insert(created);
                return toDetailVO(created);
            } catch (DuplicateKeyException duplicate) {
                applyUpdate(loginUser.getId(), question.getId(),
                        nextFavorited, nextMistake, nextMastery, nextNote, now);
            }
        } else {
            applyUpdate(loginUser.getId(), question.getId(),
                    nextFavorited, nextMistake, nextMastery, nextNote, now);
        }

        UserQuestionPractice refreshed = practiceMapper.selectOne(new QueryWrapper<UserQuestionPractice>()
                .eq("user_id", loginUser.getId())
                .eq("question_id", question.getId()));
        if (refreshed == null) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "练习状态更新失败");
        }
        return toDetailVO(refreshed);
    }

    /**
     * 分页查询当前登录用户的收藏夹或错题本，批量补齐首个可见题库 ID 与会员解锁标记。
     *
     * @param loginUser 当前登录用户
     * @param type FAVORITE 或 MISTAKE
     * @param keyword 可选题目标题搜索词
     * @param page 页码
     * @param size 每页条数
     * @return 收藏或错题条目分页
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Override
    public Page<PracticeCollectionItemVO> listCollections(
            User loginUser, String type, String keyword, int page, int size) {
        requireLogin(loginUser);
        if (page < 1) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "页码必须大于等于 1");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "每页条数需在 1 到 50 之间");
        }
        if (type == null || type.isBlank()) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "集合类型不能为空");
        }
        String normalizedType = type.trim().toUpperCase(Locale.ROOT);
        if (!"FAVORITE".equals(normalizedType) && !"MISTAKE".equals(normalizedType)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "集合类型仅支持 FAVORITE 或 MISTAKE");
        }
        boolean favoriteOnly = "FAVORITE".equals(normalizedType);
        String normalizedKeyword = keyword == null || keyword.isBlank()
                ? null
                : keyword.trim().toLowerCase(Locale.ROOT);

        IPage<PracticeCollectionRow> rowPage = practiceMapper.selectCollectionPage(
                new Page<>(page, size),
                loginUser.getId(),
                contentUserService.isAdmin(loginUser),
                favoriteOnly,
                normalizedKeyword);

        List<PracticeCollectionRow> rows = rowPage.getRecords() == null ? List.of() : rowPage.getRecords();
        Map<Long, List<QuestionBank>> banksByQuestion = resolveBanksByQuestionIds(
                rows.stream().map(PracticeCollectionRow::getQuestionId).toList());
        boolean memberAccess = contentUserService.hasMemberAccess(loginUser);
        boolean admin = contentUserService.isAdmin(loginUser);

        List<PracticeCollectionItemVO> records = rows.stream().map(row -> {
            List<QuestionBank> linkedBanks = banksByQuestion.getOrDefault(row.getQuestionId(), List.of());
            PracticeCollectionItemVO item = new PracticeCollectionItemVO();
            item.setQuestionId(row.getQuestionId());
            item.setTitle(row.getTitle());
            item.setDifficulty(row.getDifficulty());
            item.setQuestionType(row.getQuestionType());
            item.setTags(parseTags(row.getTagsJson()));
            item.setMemberOnly(Boolean.TRUE.equals(row.getMemberOnly()));
            item.setAccessible(computeAccessible(row, linkedBanks, memberAccess, admin));
            item.setBankId(selectPreferredBankId(row, linkedBanks, loginUser.getId(), memberAccess, admin));
            item.setFavorited(Objects.equals(row.getFavorited(), 1));
            item.setMistake(Objects.equals(row.getMistake(), 1));
            item.setMastery(row.getMastery() == null ? MASTERY_UNSEEN : row.getMastery());
            item.setHasNote(Objects.equals(row.getHasNote(), 1));
            item.setUpdatedAt(row.getUpdatedAt());
            return item;
        }).toList();

        Page<PracticeCollectionItemVO> result =
                new Page<>(rowPage.getCurrent(), rowPage.getSize(), rowPage.getTotal());
        result.setRecords(records);
        return result;
    }

    /**
     * 按 (user_id, question_id) 更新已存在的练习记录，支持将 note_content 显式置为 null。
     *
     * @param userId 用户 ID
     * @param questionId 题目 ID
     * @param favorited 是否收藏（0/1）
     * @param mistake 是否错题（0/1）
     * @param mastery 掌握度枚举值
     * @param noteContent 归一化笔记内容
     * @param now 更新时间
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private void applyUpdate(Long userId, Long questionId, int favorited, int mistake,
                             String mastery, String noteContent, LocalDateTime now) {
        int affected = practiceMapper.update(null, new UpdateWrapper<UserQuestionPractice>()
                .eq("user_id", userId)
                .eq("question_id", questionId)
                .set("favorited", favorited)
                .set("mistake", mistake)
                .set("mastery", mastery)
                .set("note_content", noteContent)
                .set("last_practiced_at", now)
                .set("updated_at", now));
        if (affected != 1) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "练习状态更新失败");
        }
    }

    /**
     * 校验题目存在且对当前登录用户可见（不校验 VIP 正文解锁），不可见或他人私有题统一抛 404。
     *
     * @param questionId 题目 ID
     * @param user 当前登录用户
     * @return 可见的题目实体
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private Question requireQuestionVisible(Long questionId, User user) {
        if (questionId == null || questionId <= 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "题目 ID 非法");
        }
        Question question = questionMapper.selectById(questionId);
        if (question == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }
        if (contentUserService.isAdmin(user)) {
            return question;
        }
        if (OWNER_USER.equals(question.getOwnerType())) {
            if (Objects.equals(question.getOwnerId(), user.getId())) {
                return question;
            }
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }
        if (OWNER_SYSTEM.equals(question.getOwnerType()) && hasReadyPublicBankOrOrphan(question.getId())) {
            return question;
        }
        throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
    }

    /**
     * 判断当前用户是否已解锁该题目的完整正文与笔记写入权益。
     *
     * @param question 已确认可见的题目
     * @param user 当前登录用户
     * @return 已解锁返回 true
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private boolean isQuestionAccessible(Question question, User user) {
        if (OWNER_USER.equals(question.getOwnerType()) || contentUserService.hasMemberAccess(user)) {
            return true;
        }
        if (Boolean.TRUE.equals(question.getMemberOnly())) {
            return false;
        }
        List<Long> bankIds = relationMapper.selectList(new QueryWrapper<QuestionBankQuestion>()
                        .eq("question_id", question.getId())).stream()
                .map(QuestionBankQuestion::getQuestionBankId)
                .toList();
        if (bankIds.isEmpty()) {
            return true;
        }
        return questionBankMapper.selectCount(new QueryWrapper<QuestionBank>()
                .in("id", bankIds)
                .eq("owner_type", OWNER_SYSTEM)
                .eq("visibility", VISIBILITY_PUBLIC)
                .eq("status", STATUS_READY)
                .eq("member_only", false)) > 0;
    }

    /**
     * 判断官方题目是否绑定了至少一个公开 READY 题库或属于兼容孤立官方题。
     *
     * @param questionId 题目 ID
     * @return 可公开展示标题时返回 true
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private boolean hasReadyPublicBankOrOrphan(Long questionId) {
        List<Long> bankIds = relationMapper.selectList(new QueryWrapper<QuestionBankQuestion>()
                        .eq("question_id", questionId)).stream()
                .map(QuestionBankQuestion::getQuestionBankId)
                .toList();
        if (bankIds.isEmpty()) {
            return true;
        }
        return questionBankMapper.selectCount(new QueryWrapper<QuestionBank>()
                .in("id", bankIds)
                .eq("owner_type", OWNER_SYSTEM)
                .eq("visibility", VISIBILITY_PUBLIC)
                .eq("status", STATUS_READY)) > 0;
    }

    /**
     * 批量加载题目关联的未删除题库列表，消除分页收藏/错题列表的 N+1 查询。
     *
     * @param questionIds 当前页题目 ID 列表
     * @return 题目 ID 到关联题库列表的映射
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private Map<Long, List<QuestionBank>> resolveBanksByQuestionIds(List<Long> questionIds) {
        if (questionIds == null || questionIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<QuestionBankQuestion> relations = relationMapper.selectList(
                new QueryWrapper<QuestionBankQuestion>()
                        .in("question_id", questionIds)
                        .orderByAsc("id"));
        if (relations.isEmpty()) {
            return Collections.emptyMap();
        }
        Set<Long> bankIds = relations.stream()
                .map(QuestionBankQuestion::getQuestionBankId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (bankIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, QuestionBank> bankMap = questionBankMapper.selectByIds(bankIds).stream()
                .collect(Collectors.toMap(QuestionBank::getId, Function.identity(), (a, b) -> a));

        Map<Long, List<QuestionBank>> result = new HashMap<>();
        for (QuestionBankQuestion rel : relations) {
            QuestionBank bank = bankMap.get(rel.getQuestionBankId());
            if (bank != null) {
                result.computeIfAbsent(rel.getQuestionId(), key -> new ArrayList<>()).add(bank);
            }
        }
        return result;
    }

    /**
     * 计算收藏/错题列表中单道题目的会员内容解锁状态。
     *
     * @param row 投影行
     * @param linkedBanks 关联题库列表
     * @param memberAccess 是否具备有效会员或管理员权益
     * @param admin 是否管理员
     * @return 可查看完整题干时返回 true
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private boolean computeAccessible(PracticeCollectionRow row, List<QuestionBank> linkedBanks,
                                      boolean memberAccess, boolean admin) {
        if (admin || memberAccess || OWNER_USER.equals(row.getOwnerType())) {
            return true;
        }
        if (Boolean.TRUE.equals(row.getMemberOnly())) {
            return false;
        }
        if (linkedBanks.isEmpty()) {
            return true;
        }
        return linkedBanks.stream().anyMatch(bank ->
                OWNER_SYSTEM.equals(bank.getOwnerType())
                        && VISIBILITY_PUBLIC.equals(bank.getVisibility())
                        && STATUS_READY.equals(bank.getStatus())
                        && !Boolean.TRUE.equals(bank.getMemberOnly()));
    }

    /**
     * 为收藏/错题条目挑选最优跳转题库 ID（优先挑选用户可直接进入的可见题库）。
     *
     * @param row 投影行
     * @param linkedBanks 关联题库列表
     * @param userId 当前用户 ID
     * @param memberAccess 是否具备会员访问权
     * @param admin 是否管理员
     * @return 推荐题库 ID，孤立题目返回 null
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private Long selectPreferredBankId(PracticeCollectionRow row, List<QuestionBank> linkedBanks,
                                       Long userId, boolean memberAccess, boolean admin) {
        if (linkedBanks.isEmpty()) {
            return null;
        }
        if (OWNER_USER.equals(row.getOwnerType())) {
            return linkedBanks.stream()
                    .filter(bank -> admin || Objects.equals(bank.getOwnerId(), userId))
                    .map(QuestionBank::getId)
                    .findFirst()
                    .orElse(null);
        }
        List<QuestionBank> publicReady = linkedBanks.stream()
                .filter(bank -> admin || (OWNER_SYSTEM.equals(bank.getOwnerType())
                        && VISIBILITY_PUBLIC.equals(bank.getVisibility())
                        && STATUS_READY.equals(bank.getStatus())))
                .toList();
        if (publicReady.isEmpty()) {
            return null;
        }
        if (!memberAccess && !admin) {
            for (QuestionBank bank : publicReady) {
                if (!Boolean.TRUE.equals(bank.getMemberOnly())) {
                    return bank.getId();
                }
            }
        }
        return publicReady.get(0).getId();
    }

    /**
     * 解析题目 JSON 标签列表，格式异常时安全回退为空列表。
     *
     * @param tagsJson 标签 JSON 字符串
     * @return 标签数组
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private List<String> parseTags(String tagsJson) {
        if (tagsJson == null || tagsJson.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(tagsJson, new TypeReference<List<String>>() {
            });
        } catch (Exception ignored) {
            return List.of();
        }
    }

    /**
     * 归一化笔记内容，空白文本存为 null 以保持 hasNote 统计准确。
     *
     * @param noteContent 原始笔记内容
     * @return 非空笔记或 null
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private String normalizeNote(String noteContent) {
        if (noteContent == null || noteContent.isBlank()) {
            return null;
        }
        return noteContent;
    }

    /**
     * 将空统计值兜底为 0。
     *
     * @param count 统计值
     * @return 非空长整型
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private Long defaultZero(Long count) {
        return count == null ? 0L : count;
    }

    /**
     * 校验用户已登录。
     *
     * @param loginUser 当前用户
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private void requireLogin(User loginUser) {
        if (loginUser == null || loginUser.getId() == null) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
    }

    /**
     * 将持久化实体映射为轻量状态摘要视图。
     *
     * @param row 练习记录实体
     * @return 状态摘要视图
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private QuestionPracticeStateVO toStateVO(UserQuestionPractice row) {
        QuestionPracticeStateVO view = new QuestionPracticeStateVO();
        view.setQuestionId(row.getQuestionId());
        view.setFavorited(Objects.equals(row.getFavorited(), 1));
        view.setMistake(Objects.equals(row.getMistake(), 1));
        view.setMastery(row.getMastery() == null ? MASTERY_UNSEEN : row.getMastery());
        view.setHasNote(row.getNoteContent() != null && !row.getNoteContent().isBlank());
        view.setUpdatedAt(row.getUpdatedAt());
        return view;
    }

    /**
     * 将持久化实体映射为包含完整笔记的单题详情视图。
     *
     * @param row 练习记录实体
     * @return 单题练习详情视图
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private QuestionPracticeDetailVO toDetailVO(UserQuestionPractice row) {
        QuestionPracticeDetailVO view = new QuestionPracticeDetailVO();
        view.setQuestionId(row.getQuestionId());
        view.setFavorited(Objects.equals(row.getFavorited(), 1));
        view.setMistake(Objects.equals(row.getMistake(), 1));
        view.setMastery(row.getMastery() == null ? MASTERY_UNSEEN : row.getMastery());
        boolean hasNote = row.getNoteContent() != null && !row.getNoteContent().isBlank();
        view.setHasNote(hasNote);
        view.setNoteContent(hasNote ? row.getNoteContent() : "");
        view.setUpdatedAt(row.getUpdatedAt());
        return view;
    }
}
