package com.interviewstar.platform.model.vo.questions;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.interviewstar.platform.model.entity.questions.QuestionBank;
import com.interviewstar.platform.model.vo.users.UserVO;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 题库视图，保留旧用户与题目分页字段并展示当前归属、可见性和状态。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class QuestionBankVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String title;

    private String description;

    private String picture;

    private Long userId;

    private String ownerType;

    private Long ownerId;

    private String visibility;

    private String status;

    private Boolean memberOnly;

    private Boolean accessible;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    private UserVO user;

    private Page<QuestionVO> questionPage;

    /**
     * 将题库视图转换为实体，保留旧 VO 转换契约。
     *
     * @param questionBankVO 题库视图
     * @return 题库实体，输入为空时返回 null
     */
    public static QuestionBank voToObj(QuestionBankVO questionBankVO) {
        if (questionBankVO == null) {
            return null;
        }
        QuestionBank questionBank = new QuestionBank();
        questionBank.setId(questionBankVO.getId());
        questionBank.setTitle(questionBankVO.getTitle());
        questionBank.setDescription(questionBankVO.getDescription());
        questionBank.setPicture(questionBankVO.getPicture());
        questionBank.setOwnerType(questionBankVO.getOwnerType());
        questionBank.setOwnerId(questionBankVO.getOwnerId());
        questionBank.setVisibility(questionBankVO.getVisibility());
        questionBank.setStatus(questionBankVO.getStatus());
        questionBank.setMemberOnly(questionBankVO.getMemberOnly());
        return questionBank;
    }

    /**
     * 将题库实体转换为视图，并兼容旧 userId、createTime 和 updateTime 字段。
     *
     * @param questionBank 题库实体
     * @return 题库视图，输入为空时返回 null
     */
    public static QuestionBankVO objToVo(QuestionBank questionBank) {
        if (questionBank == null) {
            return null;
        }
        QuestionBankVO view = new QuestionBankVO();
        view.setId(questionBank.getId());
        view.setTitle(questionBank.getTitle());
        view.setDescription(questionBank.getDescription());
        view.setPicture(questionBank.getPicture());
        view.setUserId(questionBank.getOwnerId());
        view.setOwnerType(questionBank.getOwnerType());
        view.setOwnerId(questionBank.getOwnerId());
        view.setVisibility(questionBank.getVisibility());
        view.setStatus(questionBank.getStatus());
        view.setMemberOnly(questionBank.getMemberOnly());
        view.setCreateTime(questionBank.getCreatedAt());
        view.setUpdateTime(questionBank.getUpdatedAt());
        return view;
    }
}
