package com.interviewstar.platform.interview.graph;

import com.interviewstar.platform.interview.model.PlannedQuestion;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 按难度分桶的候选题池，完整保留旧目标难度优先与就近回退取题算法。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class QuestionPool {

    private static final Map<String, List<String>> FALLBACK_ORDER = Map.of(
            "easy", List.of("easy", "medium", "hard"),
            "medium", List.of("medium", "easy", "hard"),
            "hard", List.of("hard", "medium", "easy"));

    private final Map<String, Deque<PlannedQuestion>> buckets;
    private int remain;

    /**
     * 按难度分桶并保持桶内旧相对顺序，未知难度归入 medium。
     *
     * @param questions 候选题
     */
    QuestionPool(List<PlannedQuestion> questions) {
        buckets = new LinkedHashMap<>();
        buckets.put("easy", new ArrayDeque<>());
        buckets.put("medium", new ArrayDeque<>());
        buckets.put("hard", new ArrayDeque<>());
        for (PlannedQuestion question : questions) {
            String level = question.getDifficulty();
            if (!buckets.containsKey(level)) {
                level = "medium";
            }
            buckets.get(level).addLast(question);
            remain++;
        }
    }

    /**
     * 判断候选池是否已取空。
     *
     * @return 取空返回 true
     */
    boolean isEmpty() {
        return remain == 0;
    }

    /**
     * 按目标难度取下一题，目标桶为空时按旧顺序就近回退。
     *
     * @param target 目标难度
     * @return 下一题，无候选时返回 null
     */
    PlannedQuestion next(String target) {
        List<String> order = FALLBACK_ORDER.getOrDefault(target, FALLBACK_ORDER.get("medium"));
        for (String level : order) {
            Deque<PlannedQuestion> bucket = buckets.get(level);
            if (bucket != null && !bucket.isEmpty()) {
                remain--;
                return bucket.pollFirst();
            }
        }
        return null;
    }
}
