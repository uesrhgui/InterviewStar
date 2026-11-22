package com.interviewstar.platform.service.questions;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.IService;
import com.interviewstar.platform.model.dto.questions.QuestionAddRequest;
import com.interviewstar.platform.model.dto.questions.QuestionEditRequest;
import com.interviewstar.platform.model.dto.questions.QuestionQueryRequest;
import com.interviewstar.platform.model.dto.questions.QuestionUpdateRequest;
import com.interviewstar.platform.model.entity.questions.Question;
import com.interviewstar.platform.model.entity.users.User;
import com.interviewstar.platform.model.vo.questions.QuestionVO;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;

/**
 * 题目服务，保留答案宇宙查询、校验和 VO 契约并统一所有权写入及索引事件。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface QuestionService extends IService<Question> {

    /**
     * 校验题目内容、标签、答案、题型和难度。
     *
     * @param question 题目实体
     * @param add 是否创建
     */
    void validQuestion(Question question, boolean add);

    /**
     * 构造旧题目查询条件并映射当前数据库列。
     *
     * @param request 查询请求
     * @return 查询条件
     */
    QueryWrapper<Question> getQueryWrapper(QuestionQueryRequest request);

    /**
     * 获取单个题目 VO。
     *
     * @param question 题目实体
     * @param request 当前请求
     * @return 题目 VO
     */
    QuestionVO getQuestionVO(Question question, HttpServletRequest request);

    /**
     * 获取题目 VO 分页。
     *
     * @param page 题目实体分页
     * @param request 当前请求
     * @return 题目 VO 分页
     */
    Page<QuestionVO> getQuestionVOPage(Page<Question> page, HttpServletRequest request);

    /**
     * 分页查询题目，保留旧 Service 契约；调用方负责管理员或可见性校验。
     *
     * @param request 查询请求
     * @return 题目分页
     */
    Page<Question> listQuestionByPage(QuestionQueryRequest request);

    /**
     * 批量删除题目，保留旧签名并从安全上下文解析当前用户。
     *
     * @param questionIdList 题目 ID 列表
     */
    void batchDeleteQuestions(List<Long> questionIdList);

    /**
     * 创建官方或个人题目，可同时绑定题库。
     *
     * @param addRequest 创建请求
     * @param bankId 目标题库 ID，可为空
     * @param user 当前用户
     * @param official 是否官方题目
     * @return 新题目 ID
     */
    long createQuestion(QuestionAddRequest addRequest, Long bankId, User user, boolean official);

    /**
     * 按管理员请求更新题目。
     *
     * @param updateRequest 更新请求
     * @param user 当前用户
     * @return 更新成功返回 true
     */
    boolean updateQuestion(QuestionUpdateRequest updateRequest, User user);

    /**
     * 按用户请求编辑题目。
     *
     * @param editRequest 编辑请求
     * @param user 当前用户
     * @return 更新成功返回 true
     */
    boolean updateQuestion(QuestionEditRequest editRequest, User user);

    /**
     * 删除题目、全部题库关系和索引内容。
     *
     * @param questionId 题目 ID
     * @param user 当前用户
     * @return 删除成功返回 true
     */
    boolean deleteQuestion(long questionId, User user);

    /**
     * 按指定用户批量删除题目。
     *
     * @param questionIdList 题目 ID 列表
     * @param user 当前用户
     */
    void batchDeleteQuestions(List<Long> questionIdList, User user);

    /**
     * 分页查询当前用户可见题目。
     *
     * @param request 查询请求
     * @param user 当前用户，可为空
     * @param onlyMine 是否仅查询本人题目
     * @return 题目分页
     */
    Page<Question> listVisibleQuestionByPage(QuestionQueryRequest request, User user, boolean onlyMine);
}
