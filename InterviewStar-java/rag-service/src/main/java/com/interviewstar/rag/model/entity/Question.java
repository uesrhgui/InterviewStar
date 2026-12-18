package com.interviewstar.rag.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 题目事实只读实体，映射 RAG 索引与权限复核所需的题目字段。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("question")
public class Question extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String title;
    private String content;
    private String answer;
    private String tagsJson;
    private String skillsJson;
    private String questionType;
    private String difficulty;
    private Boolean memberOnly;
    private String ownerType;
    private Long ownerId;
    private String contentHash;
}
