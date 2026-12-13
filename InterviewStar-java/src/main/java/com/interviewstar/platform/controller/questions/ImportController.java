package com.interviewstar.platform.controller.questions;

import com.interviewstar.platform.aop.AuditLog;
import com.interviewstar.platform.common.response.BaseResponse;
import com.interviewstar.platform.common.response.ResultUtils;
import com.interviewstar.platform.model.dto.questions.ImportTaskView;
import com.interviewstar.platform.service.questions.ImportTaskService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 题库文件导入接口，提供幂等上传与任务进度查询。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ImportController {

    private final ImportTaskService importTaskService;

    /**
     * 上传题库文件并创建或复用导入任务。
     *
     * @param bankId 目标题库 ID
     * @param file 上传文件
     * @param idempotencyKey 幂等键请求头
     * @return 导入任务视图
     */
    @PostMapping(value = "/question-banks/{bankId}/imports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @AuditLog(action = "IMPORT", resource = "QUESTION", description = "上传文件并导入题目")
    public BaseResponse<ImportTaskView> importQuestions(@PathVariable Long bankId,
            @RequestPart("file") MultipartFile file,
            @RequestHeader("Idempotency-Key") String idempotencyKey) {
        return ResultUtils.success(importTaskService.start(bankId, file, idempotencyKey));
    }

    /**
     * 查询当前用户导入任务的状态、计数和失败原因。
     *
     * @param taskId 任务 ID
     * @return 导入任务视图
     */
    @GetMapping("/imports/{taskId}")
    public BaseResponse<ImportTaskView> getImportTask(@PathVariable Long taskId) {
        return ResultUtils.success(importTaskService.get(taskId));
    }
}
