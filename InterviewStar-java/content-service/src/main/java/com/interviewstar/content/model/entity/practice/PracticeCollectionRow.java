package com.interviewstar.content.model.entity.practice;

import java.time.LocalDateTime;
import lombok.Data;

/**
 * 用户收藏夹或错题本与题目表关联分页查询的投影行对象。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class PracticeCollectionRow {

    private Long questionId;

    private String title;

    private String difficulty;

    private String questionType;

    private String tagsJson;

    private Boolean memberOnly;

    private String ownerType;

    private Long ownerId;

    private Integer favorited;

    private Integer mistake;

    private String mastery;

    private Integer hasNote;

    private LocalDateTime updatedAt;
}
