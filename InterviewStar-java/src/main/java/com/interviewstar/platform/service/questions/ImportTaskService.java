package com.interviewstar.platform.service.questions;

import com.interviewstar.platform.model.dto.questions.ImportTaskView;
import org.springframework.web.multipart.MultipartFile;

/**
 * 题库文件导入服务，提供幂等上传、异步解析和任务详情查询。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface ImportTaskService {

    /**
     * 校验文件并创建导入任务，相同用户和幂等键返回原任务。
     *
     * @param bankId 目标题库 ID
     * @param file 上传文件
     * @param idempotencyKey 客户端幂等键
     * @return 新建或已有导入任务
     */
    ImportTaskView start(Long bankId, MultipartFile file, String idempotencyKey);

    /**
     * 查询当前用户拥有的导入任务详情。
     *
     * @param taskId 任务 ID
     * @return 导入任务视图
     */
    ImportTaskView get(Long taskId);
}
