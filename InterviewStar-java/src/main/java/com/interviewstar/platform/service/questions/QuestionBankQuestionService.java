package com.interviewstar.platform.service.questions;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.IService;
import com.interviewstar.platform.model.dto.questions.QuestionBankQuestionAddRequest;
import com.interviewstar.platform.model.dto.questions.QuestionBankQuestionQueryRequest;
import com.interviewstar.platform.model.dto.questions.QuestionBankQuestionUpdateRequest;
import com.interviewstar.platform.model.entity.questions.QuestionBankQuestion;
import com.interviewstar.platform.model.entity.users.User;
import com.interviewstar.platform.model.vo.questions.QuestionBankQuestionVO;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;

/**
 * 题库题目关系服务，保留旧校验、VO 和批量绑定契约并补充权限及索引同步。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface QuestionBankQuestionService extends IService<QuestionBankQuestion> {

    /**
     * 校验关系两端实体存在。
     *
     * @param relation 关系实体
     * @param add 是否创建
     */
    void validQuestionBankQuestion(QuestionBankQuestion relation, boolean add);

    /**
     * 构造旧关系查询条件。
     *
     * @param request 查询请求
     * @return 查询条件
     */
    QueryWrapper<QuestionBankQuestion> getQueryWrapper(QuestionBankQuestionQueryRequest request);

    /**
     * 获取关系 VO。
     *
     * @param relation 关系实体
     * @param request 当前请求
     * @return 关系 VO
     */
    QuestionBankQuestionVO getQuestionBankQuestionVO(QuestionBankQuestion relation, HttpServletRequest request);

    /**
     * 获取关系 VO 分页。
     *
     * @param page 关系分页
     * @param request 当前请求
     * @return 关系 VO 分页
     */
    Page<QuestionBankQuestionVO> getQuestionBankQuestionVOPage(Page<QuestionBankQuestion> page,
            HttpServletRequest request);

    /**
     * 批量添加题目到题库。
     *
     * @param questionIdList 题目 ID 列表
     * @param questionBankId 题库 ID
     * @param loginUser 当前用户
     */
    void batchAddQuestionsToBank(List<Long> questionIdList, long questionBankId, User loginUser);

    /**
     * 批量从题库移除题目，保留旧签名并解析当前用户。
     *
     * @param questionIdList 题目 ID 列表
     * @param questionBankId 题库 ID
     */
    void batchRemoveQuestionsFromBank(List<Long> questionIdList, long questionBankId);

    /**
     * 批量保存关系和索引事件，仅供旧批量流程内部调用。
     *
     * @param relations 关系列表
     */
    void batchAddQuestionsToBankInner(List<QuestionBankQuestion> relations);

    /**
     * 在异步批量任务中使用显式用户身份锁定并保存关系。
     *
     * @param relations 关系列表
     * @param user 当前用户
     */
    void batchAddQuestionsToBankInner(List<QuestionBankQuestion> relations, User user);

    /**
     * 创建单条题库题目关系。
     *
     * @param request 创建请求
     * @param user 当前用户
     * @return 关系 ID
     */
    long createRelation(QuestionBankQuestionAddRequest request, User user);

    /**
     * 按关系 ID 删除关系。
     *
     * @param relationId 关系 ID
     * @param user 当前用户
     * @return 删除成功返回 true
     */
    boolean deleteRelation(long relationId, User user);

    /**
     * 更新关系两端并同步新旧题目的索引范围。
     *
     * @param request 更新请求
     * @param user 当前用户
     * @return 更新成功返回 true
     */
    boolean updateRelation(QuestionBankQuestionUpdateRequest request, User user);

    /**
     * 移除指定题目与题库的关系。
     *
     * @param bankId 题库 ID
     * @param questionId 题目 ID
     * @param user 当前用户
     * @return 删除成功返回 true
     */
    boolean removeRelation(long bankId, long questionId, User user);

    /**
     * 按指定用户批量移除题库题目关系。
     *
     * @param questionIdList 题目 ID 列表
     * @param questionBankId 题库 ID
     * @param user 当前用户
     */
    void batchRemoveQuestionsFromBank(List<Long> questionIdList, long questionBankId, User user);

    /**
     * 分页查询当前用户可见的关系。
     *
     * @param request 查询请求
     * @param user 当前用户，可为空
     * @param onlyMine 是否仅查询本人题库关系
     * @return 关系分页
     */
    Page<QuestionBankQuestion> listVisibleRelations(QuestionBankQuestionQueryRequest request, User user,
            boolean onlyMine);
}
