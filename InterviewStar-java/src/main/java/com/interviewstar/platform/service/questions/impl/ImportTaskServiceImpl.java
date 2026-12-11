package com.interviewstar.platform.service.questions.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.platform.common.exception.BusinessException;
import com.interviewstar.platform.common.exception.ErrorCode;
import com.interviewstar.platform.config.PlatformProperties;
import com.interviewstar.platform.mapper.questions.QuestionBankQuestionMapper;
import com.interviewstar.platform.mapper.questions.QuestionImportTaskMapper;
import com.interviewstar.platform.mapper.questions.QuestionMapper;
import com.interviewstar.platform.model.dto.questions.ImportTaskView;
import com.interviewstar.platform.model.dto.questions.QuestionBankUpdateRequest;
import com.interviewstar.platform.model.entity.questions.Question;
import com.interviewstar.platform.model.entity.questions.QuestionBank;
import com.interviewstar.platform.model.entity.questions.QuestionBankQuestion;
import com.interviewstar.platform.model.entity.questions.QuestionImportTask;
import com.interviewstar.platform.model.entity.users.User;
import com.interviewstar.platform.service.questions.ImportTaskService;
import com.interviewstar.platform.service.questions.QuestionBankService;
import com.interviewstar.platform.service.questions.QuestionContentHasher;
import com.interviewstar.platform.service.questions.QuestionIndexOutboxService;
import com.interviewstar.platform.service.questions.QuestionPermissionService;
import com.interviewstar.platform.service.questions.importer.ObjectStorage;
import com.interviewstar.platform.service.questions.importer.QuestionParser;
import com.interviewstar.platform.service.questions.loader.DocumentLoader;
import com.interviewstar.platform.service.users.UserService;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/**
 * 题库文件导入服务实现，以旧 WebSocket 上传流程为底座并改为 MySQL 幂等、任务状态与事务落库。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 *
 * TODO(Phase 8)：实现到期原始文件清理与任务明细匿名化。
 * TODO(后续可靠性)：评估非终态任务启动恢复与真实 DashScope 长请求超时适配。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ImportTaskServiceImpl implements ImportTaskService {

    private static final String PENDING = "PENDING";
    private static final String EXTRACTING = "EXTRACTING";
    private static final String PARSING = "PARSING";
    private static final String PERSISTING = "PERSISTING";
    private static final String SUCCESS = "SUCCESS";
    private static final String PARTIAL_SUCCESS = "PARTIAL_SUCCESS";
    private static final String FAILED = "FAILED";

    private final QuestionImportTaskMapper taskMapper;
    private final QuestionBankService questionBankService;
    private final QuestionPermissionService permissionService;
    private final UserService userService;
    private final DocumentLoader documentLoader;
    private final QuestionParser questionParser;
    private final ObjectStorage objectStorage;
    private final QuestionMapper questionMapper;
    private final QuestionBankQuestionMapper relationMapper;
    private final QuestionIndexOutboxService outboxService;
    private final QuestionContentHasher contentHasher;
    private final ObjectMapper objectMapper;
    private final PlatformProperties properties;
    private final PlatformTransactionManager transactionManager;

    @Qualifier("importExecutor")
    private final ExecutorService importExecutor;

    /**
     * 校验上传并创建任务，复用旧文件哈希去重思路并适配数据库幂等约束。
     *
     * @param bankId 目标题库 ID
     * @param file 上传文件
     * @param idempotencyKey 客户端幂等键
     * @return 新建或已有任务
     */
    @Override
    public ImportTaskView start(Long bankId, MultipartFile file, String idempotencyKey) {
        User user = userService.getLoginUser(null);
        permissionService.requireBankWritable(bankId, user);
        validateRequest(file, idempotencyKey);
        byte[] content = readBytes(file);
        String filename = file.getOriginalFilename();
        String key = idempotencyKey.trim();
        String fileHash = sha256(content);

        QuestionImportTask existing = taskMapper.selectByUserAndIdempotencyIncludingDeleted(user.getId(), key);
        if (existing != null) {
            return existingResult(existing, bankId, fileHash);
        }
        QuestionImportTask sameFile = latestTask(user.getId(), bankId, fileHash);
        if (sameFile != null) {
            return toView(sameFile);
        }
        enforceDailyQuota(user.getId());

        String storedFileKey = null;
        QuestionImportTask task;
        try {
            storedFileKey = objectStorage.store(user.getId(), filename, content);
            synchronized (user.getId().toString().intern()) {
                String finalStoredFileKey = storedFileKey;
                StartDecision decision = new TransactionTemplate(transactionManager).execute(status -> {
                    QuestionImportTask lockedExisting = taskMapper.selectByUserAndIdempotencyIncludingDeleted(
                            user.getId(), key);
                    if (lockedExisting != null) {
                        existingResult(lockedExisting, bankId, fileHash);
                        return new StartDecision(lockedExisting, false);
                    }
                    QuestionImportTask lockedSameFile = latestTask(user.getId(), bankId, fileHash);
                    if (lockedSameFile != null) {
                        return new StartDecision(lockedSameFile, false);
                    }
                    QuestionBank lockedBank = permissionService.requireBankWritableForUpdate(bankId, user);
                    enforceDailyQuota(user.getId());
                    QuestionImportTask candidate = newTask(lockedBank, user, filename, finalStoredFileKey, fileHash, key);
                    if (latestTask(user.getId(), null, fileHash) != null) {
                        candidate.setWarningsJson("[{\"index\":0,\"reason\":\"相同文件曾导入其他题库\"}]");
                    }
                    taskMapper.insert(candidate);
                    return new StartDecision(candidate, true);
                });
                if (decision == null) {
                    throw new BusinessException(ErrorCode.OPERATION_ERROR, "导入任务创建失败");
                }
                task = decision.task();
                if (!decision.created()) {
                    deleteQuietly(storedFileKey);
                    return toView(task);
                }
            }
        } catch (DuplicateKeyException exception) {
            deleteQuietly(storedFileKey);
            QuestionImportTask concurrent = taskMapper.selectByUserAndIdempotencyIncludingDeleted(user.getId(), key);
            if (concurrent != null) {
                return existingResult(concurrent, bankId, fileHash);
            }
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "导入任务创建失败");
        } catch (Exception exception) {
            deleteQuietly(storedFileKey);
            if (exception instanceof BusinessException businessException) {
                throw businessException;
            }
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "原始文件存储或任务创建失败");
        }

        try {
            importExecutor.execute(() -> process(task.getId()));
        } catch (RejectedExecutionException exception) {
            fail(task.getId(), "导入队列已满，请稍后重试", false);
        }
        return toView(taskMapper.selectById(task.getId()));
    }

    /**
     * 查询当前用户的导入任务，跨用户任务统一返回 404。
     *
     * @param taskId 任务 ID
     * @return 导入任务视图
     */
    @Override
    public ImportTaskView get(Long taskId) {
        User user = userService.getLoginUser(null);
        QuestionImportTask task = taskMapper.selectById(taskId);
        if (task == null || !userService.isAdmin(user) && !task.getUserId().equals(user.getId())) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }
        return toView(task);
    }

    /**
     * 按旧上传流程执行文本提取、AI 解析、MySQL 落库和索引事件状态流转。
     *
     * @param taskId 任务 ID
     */
    private void process(Long taskId) {
        try {
            updateStatus(taskId, EXTRACTING);
            QuestionImportTask task = taskMapper.selectById(taskId);
            String rawText = documentLoader.loadFile(objectStorage.resolve(task.getStoredFileKey()).toString());
            updateStatus(taskId, PARSING);
            QuestionParser.ParseResult result = questionParser.parseQuestionBank(rawText);
            recordParseResult(taskId, result);
            if (result.getQuestions().isEmpty()) {
                fail(taskId, errorSummary(result, "未能从文件中解析出有效题目"), true);
                return;
            }
            updateStatus(taskId, PERSISTING);
            persistQuestions(taskId, result);
        } catch (Exception exception) {
            log.warn("导入任务失败 taskId={} type={}", taskId, exception.getClass().getSimpleName());
            fail(taskId, safeMessage(exception), false);
        }
    }

    /**
     * 在单一事务中写入成功题目、关系、outbox、题库状态和任务计数。
     *
     * @param taskId 任务 ID
     * @param result 解析结果
     */
    private void persistQuestions(Long taskId, QuestionParser.ParseResult result) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            QuestionImportTask task = taskMapper.selectById(taskId);
            User owner = userService.getById(task.getUserId());
            if (owner == null || "BAN".equals(owner.getUserRole()) || !"ENABLED".equals(owner.getStatus())) {
                throw new BusinessException(ErrorCode.NO_AUTH_ERROR, "任务所有者已不可用");
            }
            QuestionBank bank = permissionService.requireBankWritableForUpdate(task.getQuestionBankId(), owner);
            if ("DISABLED".equals(bank.getStatus())) {
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "目标题库已禁用，不能导入");
            }
            boolean activateBank = "DRAFT".equals(bank.getStatus());
            for (QuestionParser.ParsedQuestion parsed : result.getQuestions()) {
                Question question = new Question();
                question.setTitle(title(parsed.getContent()));
                question.setContent(parsed.getContent());
                question.setAnswer(parsed.getReference().isBlank() ? null : parsed.getReference());
                question.setSkillsJson(writeJson(parsed.getSkills()));
                question.setQuestionType(parsed.getType());
                question.setDifficulty(parsed.getDifficulty());
                question.setOwnerType(bank.getOwnerType());
                question.setOwnerId(bank.getOwnerId());
                question.setSourceType("IMPORT");
                question.setImportTaskId(taskId);
                question.setCreatedBy(task.getUserId());
                question.setContentHash(contentHasher.hash(question));
                if (questionMapper.insert(question) != 1) {
                    throw new BusinessException(ErrorCode.OPERATION_ERROR, "导入题目写入失败");
                }
                QuestionBankQuestion relation = new QuestionBankQuestion();
                relation.setQuestionBankId(bank.getId());
                relation.setQuestionId(question.getId());
                if (relationMapper.insert(relation) != 1) {
                    throw new BusinessException(ErrorCode.OPERATION_ERROR, "导入题目关系写入失败");
                }
                if (!activateBank) {
                    outboxService.recordUpsert(question.getId(), question.getContentHash());
                }
            }
            if (activateBank) {
                QuestionBankUpdateRequest activate = new QuestionBankUpdateRequest();
                activate.setId(bank.getId());
                activate.setStatus("READY");
                if (!questionBankService.updateQuestionBank(activate, owner)) {
                    throw new BusinessException(ErrorCode.OPERATION_ERROR, "题库状态更新失败");
                }
            }
            task.setTotalCount(result.getTotal());
            task.setSuccessCount(result.getSuccess());
            task.setFailedCount(result.getFailed());
            task.setLlmCallCount(result.getLlmCallCount());
            task.setModelName(result.getModelName());
            task.setPromptVersion(result.getPromptVersion());
            task.setErrorSummary(writeJson(result.getErrors()));
            task.setWarningsJson(writeJson(result.getWarnings()));
            task.setStatus(result.getFailed() > 0 ? PARTIAL_SUCCESS : SUCCESS);
            task.setFinishedAt(LocalDateTime.now());
            if (taskMapper.updateById(task) != 1) {
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "导入终态写入失败");
            }
        });
    }

    /**
     * 记录解析计数和模型信息，便于查询处理中状态。
     *
     * @param taskId 任务 ID
     * @param result 解析结果
     */
    private void recordParseResult(Long taskId, QuestionParser.ParseResult result) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            QuestionImportTask task = taskMapper.selectById(taskId);
            task.setTotalCount(result.getTotal());
            task.setSuccessCount(result.getSuccess());
            task.setFailedCount(result.getFailed());
            task.setLlmCallCount(result.getLlmCallCount());
            task.setModelName(result.getModelName());
            task.setPromptVersion(result.getPromptVersion());
            task.setErrorSummary(writeJson(result.getErrors()));
            task.setWarningsJson(writeJson(result.getWarnings()));
            taskMapper.updateById(task);
        });
    }

    /**
     * 更新非终态任务状态，并在首次处理时记录开始时间。
     *
     * @param taskId 任务 ID
     * @param nextStatus 新状态
     */
    private void updateStatus(Long taskId, String nextStatus) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            QuestionImportTask task = taskMapper.selectById(taskId);
            if (task != null) {
                task.setStatus(nextStatus);
                if (task.getStartedAt() == null) {
                    task.setStartedAt(LocalDateTime.now());
                }
                taskMapper.updateById(task);
            }
        });
    }

    /**
     * 将任务标记为失败，必要时清除解析成功计数以反映未落库事实。
     *
     * @param taskId 任务 ID
     * @param message 失败摘要
     * @param preserveCounts 是否保留解析计数
     */
    private void fail(Long taskId, String message, boolean preserveCounts) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            QuestionImportTask task = taskMapper.selectById(taskId);
            if (task == null) {
                return;
            }
            task.setStatus(FAILED);
            task.setErrorSummary(message);
            if (!preserveCounts) {
                int total = task.getTotalCount() == null ? 0 : task.getTotalCount();
                task.setSuccessCount(0);
                task.setFailedCount(Math.max(1, total));
            }
            task.setFinishedAt(LocalDateTime.now());
            taskMapper.updateById(task);
        });
    }

    /**
     * 创建 PENDING 任务及默认计数和保留期限。
     *
     * @param bank 目标题库
     * @param user 当前用户
     * @param filename 原始文件名
     * @param storedFileKey 存储键
     * @param fileHash 原始字节 SHA-256
     * @param key 幂等键
     * @return 新任务
     */
    private QuestionImportTask newTask(QuestionBank bank, User user, String filename, String storedFileKey,
            String fileHash, String key) {
        QuestionImportTask task = new QuestionImportTask();
        task.setQuestionBankId(bank.getId());
        task.setUserId(user.getId());
        task.setOriginalFilename(filename);
        task.setStoredFileKey(storedFileKey);
        task.setFileHash(fileHash);
        task.setIdempotencyKey(key);
        task.setStatus(PENDING);
        task.setTotalCount(0);
        task.setSuccessCount(0);
        task.setFailedCount(0);
        task.setLlmCallCount(0);
        task.setRetentionExpiresAt(LocalDateTime.now().plus(properties.getImportTask().getRetention()));
        return task;
    }

    /**
     * 校验同幂等键请求的题库与文件哈希是否一致。
     *
     * @param existing 已存在任务
     * @param bankId 当前题库 ID
     * @param fileHash 当前文件哈希
     * @return 原任务视图
     */
    private ImportTaskView existingResult(QuestionImportTask existing, Long bankId, String fileHash) {
        if (!existing.getQuestionBankId().equals(bankId) || !existing.getFileHash().equals(fileHash)) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_CONFLICT, "幂等键已对应其他题库或文件");
        }
        return toView(existing);
    }

    /**
     * 查询最新文件哈希任务，可按题库缩小范围。
     *
     * @param userId 用户 ID
     * @param bankId 题库 ID，可为空
     * @param fileHash 文件哈希
     * @return 最新任务或 null
     */
    private QuestionImportTask latestTask(Long userId, Long bankId, String fileHash) {
        return taskMapper.selectOne(new QueryWrapper<QuestionImportTask>()
                .eq("user_id", userId)
                .eq(bankId != null, "question_bank_id", bankId)
                .eq("file_hash", fileHash)
                .orderByDesc("id").last("LIMIT 1"));
    }

    /**
     * 限制单用户每日新建导入任务数量。
     *
     * @param userId 用户 ID
     */
    private void enforceDailyQuota(Long userId) {
        long count = taskMapper.selectCount(new QueryWrapper<QuestionImportTask>()
                .eq("user_id", userId).ge("created_at", LocalDate.now().atStartOfDay()));
        if (count >= properties.getImportTask().getMaxDailyImports()) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS_ERROR, "每日导入次数不能超过 "
                    + properties.getImportTask().getMaxDailyImports());
        }
    }

    /**
     * 校验文件、文件名、扩展名、MIME、大小和幂等键。
     *
     * @param file 上传文件
     * @param idempotencyKey 幂等键
     */
    private void validateRequest(MultipartFile file, String idempotencyKey) {
        if (file == null || file.isEmpty() || file.getSize() == 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "文件内容为空");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.trim().length() > 128) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "幂等键不能为空且不能超过 128 字符");
        }
        if (file.getSize() > properties.getImportTask().getMaxFileSize()) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "文件大小不能超过 32MB");
        }
        String filename = file.getOriginalFilename();
        if (filename == null || filename.isBlank() || filename.contains("/") || filename.contains("\\")
                || ".".equals(filename) || "..".equals(filename)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "文件名非法");
        }
        String extension = filename.substring(filename.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        if (!List.of("pdf", "docx", "md", "markdown", "txt").contains(extension)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "仅支持 PDF、DOCX、MD、TXT 文件");
        }
        String mime = file.getContentType() == null ? "" : file.getContentType().split(";")[0].toLowerCase(Locale.ROOT);
        validateMime(extension, mime);
    }

    /**
     * 校验声明 MIME 与扩展名是否兼容。
     *
     * @param extension 文件扩展名
     * @param mime 声明 MIME
     */
    private void validateMime(String extension, String mime) {
        boolean valid = switch (extension) {
            case "pdf" -> mime.equals("application/pdf") || mime.equals("application/octet-stream");
            case "docx" -> mime.equals("application/vnd.openxmlformats-officedocument.wordprocessingml.document")
                    || mime.equals("application/zip") || mime.equals("application/octet-stream");
            default -> mime.equals("text/plain") || mime.equals("text/markdown") || mime.equals("text/x-markdown")
                    || mime.equals("application/octet-stream");
        };
        if (!valid) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "文件扩展名与 MIME 类型不匹配");
        }
    }

    /**
     * 读取文件并复核大小和实际内容签名。
     *
     * @param file 上传文件
     * @return 原始文件字节
     */
    private byte[] readBytes(MultipartFile file) {
        try {
            byte[] content = file.getBytes();
            if (content.length == 0) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "文件内容为空");
            }
            if (content.length > properties.getImportTask().getMaxFileSize()) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "文件大小不能超过 32MB");
            }
            String filename = file.getOriginalFilename();
            String extension = filename.substring(filename.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
            validateSignature(extension, content);
            return content;
        } catch (IOException exception) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "文件读取失败");
        }
    }

    /**
     * 校验 PDF/DOCX 魔数或文本 UTF-8 编码，避免仅伪造扩展名。
     *
     * @param extension 文件扩展名
     * @param content 文件字节
     */
    private void validateSignature(String extension, byte[] content) {
        if ("pdf".equals(extension)) {
            String header = new String(content, 0, Math.min(5, content.length), StandardCharsets.US_ASCII);
            if (!header.equals("%PDF-")) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "PDF 文件签名不正确");
            }
            return;
        }
        if ("docx".equals(extension)) {
            if (content.length < 4 || content[0] != 'P' || content[1] != 'K') {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "DOCX 文件签名不正确");
            }
            return;
        }
        try {
            StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(content));
        } catch (CharacterCodingException exception) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "文本文件必须使用 UTF-8 编码");
        }
    }

    /**
     * 计算原始文件字节 SHA-256，而不是 Base64 文本哈希。
     *
     * @param content 原始字节
     * @return 十六进制哈希
     */
    private String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("JDK 缺少 SHA-256 摘要算法", exception);
        }
    }

    /**
     * 将题目内容首行截取为数据库标题。
     *
     * @param content 题目内容
     * @return 不超过 80 字符的标题
     */
    private String title(String content) {
        String firstLine = content.trim().lines().findFirst().orElse(content).trim();
        return firstLine.length() <= 80 ? firstLine : firstLine.substring(0, 80);
    }

    /**
     * 将对象序列化为任务错误、警告或技能 JSON。
     *
     * @param value 待序列化对象
     * @return JSON 文本
     */
    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "导入结果序列化失败");
        }
    }

    /**
     * 汇总解析错误或使用默认失败提示。
     *
     * @param result 解析结果
     * @param fallback 默认提示
     * @return 失败摘要
     */
    private String errorSummary(QuestionParser.ParseResult result, String fallback) {
        return result.getErrors().isEmpty() ? fallback : writeJson(result.getErrors());
    }

    /**
     * 生成不泄露原始文件内容的异常摘要。
     *
     * @param exception 原异常
     * @return 用户可理解的失败摘要
     */
    private String safeMessage(Exception exception) {
        if (exception instanceof BusinessException) {
            return exception.getMessage();
        }
        if (exception instanceof IOException) {
            return exception.getMessage();
        }
        return "文件解析或导入失败，请检查文件内容与模型响应";
    }

    /**
     * 将任务实体转换为查询视图，不暴露服务器存储路径。
     *
     * @param task 任务实体
     * @return 任务视图
     */
    private ImportTaskView toView(QuestionImportTask task) {
        ImportTaskView view = new ImportTaskView();
        view.setId(task.getId());
        view.setQuestionBankId(task.getQuestionBankId());
        view.setOriginalFilename(task.getOriginalFilename());
        view.setFileHash(task.getFileHash());
        view.setStatus(task.getStatus());
        view.setTotalCount(task.getTotalCount());
        view.setSuccessCount(task.getSuccessCount());
        view.setFailedCount(task.getFailedCount());
        view.setErrorSummary(task.getErrorSummary());
        view.setWarningsJson(task.getWarningsJson());
        view.setModelName(task.getModelName());
        view.setPromptVersion(task.getPromptVersion());
        view.setLlmCallCount(task.getLlmCallCount());
        view.setCreatedAt(task.getCreatedAt());
        view.setStartedAt(task.getStartedAt());
        view.setFinishedAt(task.getFinishedAt());
        return view;
    }

    /**
     * 导入任务预留结果，区分新建任务与并发复用任务。
     *
     * @param task 任务实体
     * @param created 是否新建
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private record StartDecision(QuestionImportTask task, boolean created) {
    }

    /**
     * 尽力清理任务创建失败时产生的孤儿文件。
     *
     * @param storedFileKey 存储键
     */
    private void deleteQuietly(String storedFileKey) {
        if (storedFileKey != null) {
            try {
                objectStorage.delete(storedFileKey);
            } catch (IOException exception) {
                log.warn("清理失败上传文件时发生异常");
            }
        }
    }
}
