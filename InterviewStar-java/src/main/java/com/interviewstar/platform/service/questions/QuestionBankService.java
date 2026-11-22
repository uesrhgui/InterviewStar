package com.interviewstar.platform.service.questions;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.IService;
import com.interviewstar.platform.model.dto.questions.QuestionBankAddRequest;
import com.interviewstar.platform.model.dto.questions.QuestionBankEditRequest;
import com.interviewstar.platform.model.dto.questions.QuestionBankQueryRequest;
import com.interviewstar.platform.model.dto.questions.QuestionBankUpdateRequest;
import com.interviewstar.platform.model.entity.questions.QuestionBank;
import com.interviewstar.platform.model.entity.users.User;
import com.interviewstar.platform.model.vo.questions.QuestionBankVO;
import jakarta.servlet.http.HttpServletRequest;

/**
 * 题库服务，保留答案宇宙校验、查询和 VO 契约并提供统一所有权 CRUD。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface QuestionBankService extends IService<QuestionBank> {

    /**
     * 校验题库标题、描述和图片长度。
     *
     * @param questionBank 题库实体
     * @param add 是否创建
     */
    void validQuestionBank(QuestionBank questionBank, boolean add);

    /**
     * 构造旧题库查询条件并映射当前数据库列。
     *
     * @param request 查询请求
     * @return 查询条件
     */
    QueryWrapper<QuestionBank> getQueryWrapper(QuestionBankQueryRequest request);

    /**
     * 获取单个题库 VO。
     *
     * @param questionBank 题库实体
     * @param request 当前请求
     * @return 题库 VO
     */
    QuestionBankVO getQuestionBankVO(QuestionBank questionBank, HttpServletRequest request);

    /**
     * 获取题库 VO 分页。
     *
     * @param page 题库实体分页
     * @param request 当前请求
     * @return 题库 VO 分页
     */
    Page<QuestionBankVO> getQuestionBankVOPage(Page<QuestionBank> page, HttpServletRequest request);

    /**
     * 创建官方或个人题库。
     *
     * @param addRequest 创建请求
     * @param user 当前用户
     * @param official 是否官方题库
     * @return 新题库 ID
     */
    long createQuestionBank(QuestionBankAddRequest addRequest, User user, boolean official);

    /**
     * 按管理员更新请求修改题库。
     *
     * @param updateRequest 更新请求
     * @param user 当前用户
     * @return 更新成功返回 true
     */
    boolean updateQuestionBank(QuestionBankUpdateRequest updateRequest, User user);

    /**
     * 按用户编辑请求修改题库。
     *
     * @param editRequest 编辑请求
     * @param user 当前用户
     * @return 更新成功返回 true
     */
    boolean updateQuestionBank(QuestionBankEditRequest editRequest, User user);

    /**
     * 删除题库并级联处理仅属于该题库的个人题目。
     *
     * @param bankId 题库 ID
     * @param user 当前用户
     * @return 删除成功返回 true
     */
    boolean deleteQuestionBank(long bankId, User user);

    /**
     * 分页查询当前用户可见的题库。
     *
     * @param queryRequest 查询请求
     * @param user 当前用户，可为空
     * @param onlyMine 是否仅查询本人题库
     * @return 题库分页
     */
    Page<QuestionBank> listVisibleQuestionBanks(QuestionBankQueryRequest queryRequest, User user, boolean onlyMine);
}
