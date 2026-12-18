package com.interviewstar.rag.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 题目索引 outbox 实体，记录待同步到派生索引的 UPSERT 或 DELETE 事件。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@TableName("question_index_outbox")
public class QuestionIndexOutbox {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long questionId;
    private String eventType;
    private String contentHash;
    private String status;
    private Integer retryCount;
    private LocalDateTime nextRetryAt;
    private String lastError;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
