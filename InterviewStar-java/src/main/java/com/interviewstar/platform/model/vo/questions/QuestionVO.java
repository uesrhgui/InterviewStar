package com.interviewstar.platform.model.vo.questions;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.platform.common.exception.BusinessException;
import com.interviewstar.platform.common.exception.ErrorCode;
import com.interviewstar.platform.model.entity.questions.Question;
import com.interviewstar.platform.model.vo.users.UserVO;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Data;

/**
 * 题目视图，保留旧标签列表、用户和时间字段并展示新题型、难度与归属。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class QuestionVO implements Serializable {

    private static final long serialVersionUID = 1L;
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() { };

    private Long id;

    private String title;

    private String content;

    private String answer;

    private Long userId;

    private String ownerType;

    private Long ownerId;

    private String questionType;

    private String difficulty;

    private Boolean memberOnly;

    private Boolean accessible;

    private String contentHash;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    private List<String> tagList;

    private List<String> skillList;

    private UserVO user;

    /**
     * 将题目视图转换为实体，并把标签列表序列化为数据库 JSON。
     *
     * @param questionVO 题目视图
     * @return 题目实体，输入为空时返回 null
     */
    public static Question voToObj(QuestionVO questionVO) {
        if (questionVO == null) {
            return null;
        }
        Question question = new Question();
        question.setId(questionVO.getId());
        question.setTitle(questionVO.getTitle());
        question.setContent(questionVO.getContent());
        question.setAnswer(questionVO.getAnswer());
        question.setOwnerType(questionVO.getOwnerType());
        question.setOwnerId(questionVO.getOwnerId());
        question.setQuestionType(questionVO.getQuestionType());
        question.setDifficulty(questionVO.getDifficulty());
        question.setMemberOnly(questionVO.getMemberOnly());
        question.setTagsJson(writeList(questionVO.getTagList()));
        question.setSkillsJson(writeList(questionVO.getSkillList()));
        return question;
    }

    /**
     * 将题目实体转换为视图，并解析标签和技能 JSON。
     *
     * @param question 题目实体
     * @return 题目视图，输入为空时返回 null
     */
    public static QuestionVO objToVo(Question question) {
        if (question == null) {
            return null;
        }
        QuestionVO view = new QuestionVO();
        view.setId(question.getId());
        view.setTitle(question.getTitle());
        view.setContent(question.getContent());
        view.setAnswer(question.getAnswer());
        view.setUserId(question.getOwnerId());
        view.setOwnerType(question.getOwnerType());
        view.setOwnerId(question.getOwnerId());
        view.setQuestionType(question.getQuestionType());
        view.setDifficulty(question.getDifficulty());
        view.setMemberOnly(question.getMemberOnly());
        view.setContentHash(question.getContentHash());
        view.setCreateTime(question.getCreatedAt());
        view.setUpdateTime(question.getUpdatedAt());
        view.setTagList(readList(question.getTagsJson()));
        view.setSkillList(readList(question.getSkillsJson()));
        return view;
    }

    /**
     * 将字符串列表写为 JSON 数组。
     *
     * @param values 字符串列表
     * @return JSON 数组文本，列表为空时返回 null
     */
    private static String writeList(List<String> values) {
        if (values == null) {
            return null;
        }
        try {
            return OBJECT_MAPPER.writeValueAsString(values);
        } catch (JsonProcessingException exception) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "标签格式错误");
        }
    }

    /**
     * 读取数据库 JSON 字符串数组，空值按空列表处理。
     *
     * @param json JSON 文本
     * @return 字符串列表
     */
    private static List<String> readList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return OBJECT_MAPPER.readValue(json, STRING_LIST);
        } catch (JsonProcessingException exception) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "题目标签数据格式错误");
        }
    }
}
