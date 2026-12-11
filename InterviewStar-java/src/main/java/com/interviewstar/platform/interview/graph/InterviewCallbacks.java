package com.interviewstar.platform.interview.graph;

import com.interviewstar.platform.interview.model.AnswerScore;

/**
 * 面试过程回调，保留旧阶段、题目、评分、报告、复习计划与阻塞回答协议。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface InterviewCallbacks {

    /**
     * 推送阶段变化。
     *
     * @param stage 阶段标识
     * @param msg 中文说明
     */
    void onStageChange(String stage, String msg);

    /**
     * 推送带数量进度的阶段变化，默认兼容旧两参数回调。
     *
     * @param stage 阶段标识
     * @param msg 中文说明
     * @param current 已完成数量
     * @param total 总数量
     */
    default void onStageChange(String stage, String msg, int current, int total) {
        onStageChange(stage, msg);
    }

    /**
     * 推送题目，调用前必须已完成快照持久化。
     *
     * @param questionNum 题号
     * @param content 展示内容
     */
    void onQuestion(int questionNum, String content);

    /**
     * 推送带总题数的题目事件，默认兼容旧两参数回调。
     *
     * @param questionNum 题号
     * @param content 展示内容
     * @param total 本次面试总题数
     */
    default void onQuestion(int questionNum, String content, int total) {
        onQuestion(questionNum, content);
    }

    /**
     * 推送真实评分。
     *
     * @param score 评分结果
     */
    void onScore(AnswerScore score);

    /**
     * 推送报告，保留给 Phase 8。
     *
     * @param report 报告内容
     */
    void onReport(String report);

    /**
     * 推送复习计划，保留给 Phase 8。
     *
     * @param plan 复习计划
     */
    void onReviewPlan(String plan);

    /**
     * 阻塞获取用户回答，支持主动退出、线程中断和断线超时。
     *
     * @return 用户回答
     * @throws InterruptedException 线程中断
     * @throws UserQuitException 主动退出
     * @throws InterviewInterruptedException 断线超时
     */
    String getUserAnswer() throws InterruptedException, UserQuitException, InterviewInterruptedException;
}
