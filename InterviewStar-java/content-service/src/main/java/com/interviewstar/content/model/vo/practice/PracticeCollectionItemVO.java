package com.interviewstar.content.model.vo.practice;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Data;

/**
 * 收藏夹与错题本分页列表条目视图，包含关联题目真实标题、难度、题型、可见题库 ID 与会员解锁状态。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class PracticeCollectionItemVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long questionId;

    private String title;

    private String difficulty;

    private String questionType;

    private List<String> tags;

    private Boolean memberOnly;

    private Boolean accessible;

    private Long bankId;

    private Boolean favorited;

    private Boolean mistake;

    private String mastery;

    private Boolean hasNote;

    private LocalDateTime updatedAt;
}
