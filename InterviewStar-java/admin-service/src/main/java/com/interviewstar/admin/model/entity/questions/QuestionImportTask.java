package com.interviewstar.admin.model.entity.questions;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 导入任务只读投影，供系统总览聚合导入任务状态数量。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@TableName("question_import_task")
public class QuestionImportTask {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String status;
    private LocalDateTime createdAt;

    @TableLogic
    private Integer deleted;
}
