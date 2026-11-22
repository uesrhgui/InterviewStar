package com.interviewstar.platform.service.questions;

import com.interviewstar.platform.model.entity.questions.Question;
import com.interviewstar.platform.model.entity.questions.QuestionBank;
import com.interviewstar.platform.model.entity.users.User;
import java.util.List;

/**
 * 题库权限服务，统一执行官方只读、个人所有权、跨用户隐藏和关系归属校验。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface QuestionPermissionService {

    /**
     * 获取当前用户可读的题库，不存在或不可见时抛出 404。
     *
     * @param bankId 题库 ID
     * @param user 当前用户，可为空
     * @return 可访问题库
     */
    QuestionBank requireBankReadable(Long bankId, User user);

    /**
     * 获取当前用户可写的题库，官方非管理员返回 403，他人私有资源返回 404。
     *
     * @param bankId 题库 ID
     * @param user 当前用户
     * @return 可写题库
     */
    QuestionBank requireBankWritable(Long bankId, User user);

    /**
     * 获取当前用户可读的题目。
     *
     * @param questionId 题目 ID
     * @param user 当前用户，可为空
     * @return 可访问题目
     */
    Question requireQuestionReadable(Long questionId, User user);

    /**
     * 获取当前用户可写的题目。
     *
     * @param questionId 题目 ID
     * @param user 当前用户
     * @return 可写题目
     */
    Question requireQuestionWritable(Long questionId, User user);

    /**
     * 校验题库与题目可由当前用户绑定，且归属类型和所有者兼容。
     *
     * @param bankId 题库 ID
     * @param questionId 题目 ID
     * @param user 当前用户
     */
    void validateRelation(Long bankId, Long questionId, User user);

    /**
     * 在当前事务中锁定并校验可写题库。
     *
     * @param bankId 题库 ID
     * @param user 当前用户
     * @return 已锁定题库
     */
    QuestionBank requireBankWritableForUpdate(Long bankId, User user);

    /**
     * 在当前事务中锁定并校验可写题目。
     *
     * @param questionId 题目 ID
     * @param user 当前用户
     * @return 已锁定题目
     */
    Question requireQuestionWritableForUpdate(Long questionId, User user);

    /**
     * 在当前事务中锁定并校验可读题目。
     *
     * @param questionId 题目 ID
     * @param user 当前用户，可为空
     * @return 已锁定题目
     */
    Question requireQuestionReadableForUpdate(Long questionId, User user);

    /**
     * 按题库后题目的顺序锁定关系两端，并在锁内重查权限和归属兼容性。
     *
     * @param bankId 题库 ID
     * @param questionId 题目 ID
     * @param user 当前用户
     */
    void validateRelationForUpdate(Long bankId, Long questionId, User user);

    /**
     * 查询当前用户可见的题库；onlyMine 为 true 时只返回个人题库。
     *
     * @param user 当前用户，可为空
     * @param onlyMine 是否仅查询本人题库
     * @return 可访问题库列表
     */
    List<QuestionBank> listVisibleBanks(User user, boolean onlyMine);

    /**
     * 查询 AI 可检索的题库，排除禁用题库和他人私有题库。
     *
     * @param userId 当前用户 ID
     * @return 可检索题库列表
     */
    List<QuestionBank> listIndexableBanks(Long userId);
}
