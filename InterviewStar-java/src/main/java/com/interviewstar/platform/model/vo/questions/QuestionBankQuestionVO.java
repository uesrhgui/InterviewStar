package com.interviewstar.platform.model.vo.questions;

import com.interviewstar.platform.model.entity.questions.QuestionBankQuestion;
import com.interviewstar.platform.model.vo.users.UserVO;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Data;

/**
 * 题库题目关系视图，保留旧关系 ID、标签和用户字段以兼容原接口响应。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class QuestionBankQuestionVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private Long questionBankId;

    private Long questionId;

    private Long userId;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    private List<String> tagList;

    private UserVO user;

    /**
     * 将关系视图转换为实体。
     *
     * @param view 关系视图
     * @return 关系实体，输入为空时返回 null
     */
    public static QuestionBankQuestion voToObj(QuestionBankQuestionVO view) {
        if (view == null) {
            return null;
        }
        QuestionBankQuestion relation = new QuestionBankQuestion();
        relation.setId(view.getId());
        relation.setQuestionBankId(view.getQuestionBankId());
        relation.setQuestionId(view.getQuestionId());
        return relation;
    }

    /**
     * 将关系实体转换为视图。
     *
     * @param relation 关系实体
     * @return 关系视图，输入为空时返回 null
     */
    public static QuestionBankQuestionVO objToVo(QuestionBankQuestion relation) {
        if (relation == null) {
            return null;
        }
        QuestionBankQuestionVO view = new QuestionBankQuestionVO();
        view.setId(relation.getId());
        view.setQuestionBankId(relation.getQuestionBankId());
        view.setQuestionId(relation.getQuestionId());
        view.setCreateTime(relation.getCreatedAt());
        return view;
    }
}
