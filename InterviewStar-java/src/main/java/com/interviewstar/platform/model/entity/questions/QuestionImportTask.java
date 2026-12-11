package com.interviewstar.platform.model.entity.questions;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 题库文件导入任务实体，映射文件哈希、幂等、状态、解析计数、模型版本和保留期限。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@TableName("question_import_task")
public class QuestionImportTask implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long questionBankId;

    private Long userId;

    private String originalFilename;

    private String storedFileKey;

    private String fileHash;

    private String idempotencyKey;

    private String status;

    private Integer totalCount;

    private Integer successCount;

    private Integer failedCount;

    private String errorSummary;

    private String warningsJson;

    private String modelName;

    private String promptVersion;

    private Integer llmCallCount;

    private LocalDateTime retentionExpiresAt;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    private LocalDateTime startedAt;

    private LocalDateTime finishedAt;

    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private Integer deleted;
}
