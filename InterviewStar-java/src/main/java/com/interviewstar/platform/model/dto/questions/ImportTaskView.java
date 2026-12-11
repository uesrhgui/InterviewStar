package com.interviewstar.platform.model.dto.questions;

import java.time.LocalDateTime;
import lombok.Data;

/**
 * 导入任务查询视图，向任务所有者展示处理状态、计数、失败原因和模型追踪信息。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class ImportTaskView {

    private Long id;

    private Long questionBankId;

    private String originalFilename;

    private String fileHash;

    private String status;

    private Integer totalCount;

    private Integer successCount;

    private Integer failedCount;

    private String errorSummary;

    private String warningsJson;

    private String modelName;

    private String promptVersion;

    private Integer llmCallCount;

    private LocalDateTime createdAt;

    private LocalDateTime startedAt;

    private LocalDateTime finishedAt;
}
