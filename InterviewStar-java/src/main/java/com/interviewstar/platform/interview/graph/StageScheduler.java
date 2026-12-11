package com.interviewstar.platform.interview.graph;

import com.interviewstar.platform.interview.model.PlannedQuestion;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 面试阶段化取题与动态难度调度器，保留旧 BASIC→EXPERIENCE→DESIGN 和 8/5/2 纯算法。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class StageScheduler {

    /**
     * 单个面试阶段的题型与实际提问上限。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    record StageConfig(String type, int askNum) {
    }

    /**
     * 难度调整函数，由 QuestionPlanner 旧算法注入。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @FunctionalInterface
    interface AdjustFunc {
        /**
         * 根据当前难度与连续答题结果计算下一题难度。
         *
         * @param current 当前难度
         * @param consecRight 连续高分次数
         * @param consecWrong 连续低分次数
         * @return 下一题难度
         */
        String adjust(String current, int consecRight, int consecWrong);
    }

    static final List<StageConfig> DEFAULT_STAGES = List.of(
            new StageConfig("basic", 8),
            new StageConfig("experience", 5),
            new StageConfig("design", 2));

    private final List<StageConfig> stages;
    private final Map<String, List<PlannedQuestion>> byType;
    private final AdjustFunc adjust;
    private int stageIdx;
    private QuestionPool pool;
    private int stageAsked;
    private boolean started;
    private String difficulty;
    private int consecRight;
    private int consecWrong;

    /**
     * 按题型分组候选题并创建调度器。
     *
     * @param stages 阶段配置
     * @param questions 候选题
     * @param adjust 难度调整函数
     */
    StageScheduler(List<StageConfig> stages, List<PlannedQuestion> questions, AdjustFunc adjust) {
        this.stages = stages;
        this.adjust = adjust;
        this.byType = new LinkedHashMap<>();
        for (PlannedQuestion question : questions) {
            byType.computeIfAbsent(question.getType(), key -> new ArrayList<>()).add(question);
        }
    }

    /**
     * 预计算每阶段 min(提问上限, 候选库存) 的总和。
     *
     * @return 实际总提问数
     */
    int totalToAsk() {
        int total = 0;
        for (StageConfig stage : stages) {
            int count = byType.getOrDefault(stage.type(), List.of()).size();
            total += Math.min(count, stage.askNum());
        }
        return total;
    }

    /**
     * 取下一题并在进入新阶段时重置 medium 与连续计数，全部完成返回 null。
     *
     * @return 被抽中的题目及抽取时难度
     */
    Picked next() {
        while (true) {
            if (pool == null || stageAsked >= stages.get(stageIdx).askNum() || pool.isEmpty()) {
                if (!advanceStage()) {
                    return null;
                }
            }
            PlannedQuestion picked = pool.next(difficulty);
            if (picked == null) {
                pool = null;
                continue;
            }
            stageAsked++;
            return new Picked(picked, difficulty);
        }
    }

    /**
     * 推进到下一个有候选题的阶段并重置阶段内状态。
     *
     * @return 没有更多阶段时返回 false
     */
    private boolean advanceStage() {
        int from = started ? stageIdx + 1 : 0;
        for (int i = from; i < stages.size(); i++) {
            List<PlannedQuestion> candidates = byType.get(stages.get(i).type());
            if (candidates == null || candidates.isEmpty()) {
                continue;
            }
            stageIdx = i;
            pool = new QuestionPool(candidates);
            stageAsked = 0;
            difficulty = "medium";
            consecRight = 0;
            consecWrong = 0;
            started = true;
            return true;
        }
        return false;
    }

    /**
     * 按 70 分阈值记录连续答对/答错并调用旧难度调整函数。
     *
     * @param score 本题分数
     */
    void record(double score) {
        if (score >= 70) {
            consecRight++;
            consecWrong = 0;
        } else {
            consecWrong++;
            consecRight = 0;
        }
        difficulty = adjust.adjust(difficulty, consecRight, consecWrong);
    }

    /**
     * 获取当前连续高分次数。
     *
     * @return 连续高分次数
     */
    int getConsecRight() {
        return consecRight;
    }

    /**
     * 获取当前连续低分次数。
     *
     * @return 连续低分次数
     */
    int getConsecWrong() {
        return consecWrong;
    }

    /**
     * 下一题结果，包含原候选题与抽取时难度。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    record Picked(PlannedQuestion question, String difficulty) {
    }
}
