package com.interviewstar.platform.interview.agent;

/**
 * 评分失败异常，表示模型输出在有限重试后仍无法解析或评分越界，禁止用默认分数替代。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public class ScoreEvaluationException extends RuntimeException {

    /**
     * 创建评分失败异常。
     *
     * @param message 中文失败原因
     */
    public ScoreEvaluationException(String message) {
        super(message);
    }

    /**
     * 创建包含底层原因的评分失败异常。
     *
     * @param message 中文失败原因
     * @param cause 底层异常
     */
    public ScoreEvaluationException(String message, Throwable cause) {
        super(message, cause);
    }
}
