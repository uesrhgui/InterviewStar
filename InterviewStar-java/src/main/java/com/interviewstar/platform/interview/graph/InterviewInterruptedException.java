package com.interviewstar.platform.interview.graph;

/**
 * 面试断线超时异常，用于停止等待回答并将当前会话标记为 INTERRUPTED。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public class InterviewInterruptedException extends RuntimeException {

    /**
     * 创建断线超时异常。
     */
    public InterviewInterruptedException() {
        super("面试断线超过允许的重连时间");
    }
}
