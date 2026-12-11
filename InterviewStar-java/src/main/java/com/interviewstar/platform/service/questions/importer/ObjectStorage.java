package com.interviewstar.platform.service.questions.importer;

import java.io.IOException;
import java.nio.file.Path;

/**
 * 原始上传文件存储接口，隔离业务任务与具体文件系统实现。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface ObjectStorage {

    /**
     * 安全存储原始文件并返回存储键。
     *
     * @param userId 文件所有者 ID
     * @param originalFilename 已校验的原始文件名
     * @param content 原始文件字节
     * @return 存储键
     * @throws IOException 写入失败时抛出
     */
    String store(Long userId, String originalFilename, byte[] content) throws IOException;

    /**
     * 将存储键解析为受控目录内的文件路径。
     *
     * @param storedFileKey 存储键
     * @return 文件路径
     */
    Path resolve(String storedFileKey);

    /**
     * 删除指定存储键对应的文件，用于失败清理。
     *
     * @param storedFileKey 存储键
     * @throws IOException 删除失败时抛出
     */
    void delete(String storedFileKey) throws IOException;
}
