package com.interviewstar.platform.service.questions;

import com.interviewstar.platform.model.entity.questions.Question;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * 题目内容哈希组件，统一手工维护与文件导入的 SHA-256 计算规则。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Component
public class QuestionContentHasher {

    /**
     * 按标题、内容、答案、标签、技能、题型和难度计算稳定 SHA-256。
     *
     * @param question 题目实体
     * @return 64 位小写十六进制哈希
     */
    public String hash(Question question) {
        String canonical = List.of(
                hashPart(question.getTitle()), hashPart(question.getContent()), hashPart(question.getAnswer()),
                hashPart(question.getTagsJson()), hashPart(question.getSkillsJson()),
                hashPart(question.getQuestionType()), hashPart(question.getDifficulty())).stream()
                .collect(Collectors.joining("|"));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("JDK 缺少 SHA-256 摘要算法", exception);
        }
    }

    /**
     * 为哈希字段添加 UTF-8 字节长度前缀，避免拼接歧义。
     *
     * @param value 字段值
     * @return 无歧义哈希片段
     */
    private String hashPart(String value) {
        if (value == null) {
            return "-1:";
        }
        return value.getBytes(StandardCharsets.UTF_8).length + ":" + value;
    }
}
