package com.interviewstar.platform.service.questions.importer;

import com.interviewstar.platform.common.exception.BusinessException;
import com.interviewstar.platform.common.exception.ErrorCode;
import com.interviewstar.platform.config.PlatformProperties;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 本地受控目录文件存储，只使用用户 ID、UUID 和安全扩展名生成存储键。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Component
@RequiredArgsConstructor
public class LocalObjectStorage implements ObjectStorage {

    private final PlatformProperties properties;

    /**
     * 将原始字节写入用户隔离目录，文件名使用 UUID，避免路径穿越与覆盖。
     *
     * @param userId 文件所有者 ID
     * @param originalFilename 原始文件名，仅用于提取扩展名
     * @param content 原始文件字节
     * @return 存储键
     * @throws IOException 写入失败时抛出
     */
    @Override
    public String store(Long userId, String originalFilename, byte[] content) throws IOException {
        String extension = extension(originalFilename);
        String key = userId + "/" + UUID.randomUUID() + extension;
        Path target = resolve(key);
        Files.createDirectories(target.getParent());
        Files.write(target, content, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        return key;
    }

    /**
     * 解析存储键并拒绝任何逃出受控根目录的路径。
     *
     * @param storedFileKey 存储键
     * @return 规范化文件路径
     */
    @Override
    public Path resolve(String storedFileKey) {
        Path root = Path.of(properties.getImportTask().getStorageDir()).toAbsolutePath().normalize();
        Path target = root.resolve(storedFileKey).normalize();
        if (!target.startsWith(root)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "文件存储路径非法");
        }
        return target;
    }

    /**
     * 删除受控目录内的文件，用于任务创建失败后的清理。
     *
     * @param storedFileKey 存储键
     * @throws IOException 删除失败时抛出
     */
    @Override
    public void delete(String storedFileKey) throws IOException {
        Files.deleteIfExists(resolve(storedFileKey));
    }

    /**
     * 提取小写扩展名。
     *
     * @param filename 原始文件名
     * @return 带点扩展名，无扩展名时返回空字符串
     */
    private String extension(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot >= 0 ? filename.substring(dot).toLowerCase(Locale.ROOT) : "";
    }
}
