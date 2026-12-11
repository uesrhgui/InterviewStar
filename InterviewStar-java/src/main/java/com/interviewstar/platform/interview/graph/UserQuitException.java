package com.interviewstar.platform.interview.graph;

/**
 * 用户主动终止面试异常，保留旧 ErrUserQuit 对应语义。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public class UserQuitException extends Exception {

    /**
     * 创建主动终止异常。
     */
    public UserQuitException() {
        super("用户主动终止面试");
    }
}
