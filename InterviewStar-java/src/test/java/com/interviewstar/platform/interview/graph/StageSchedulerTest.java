package com.interviewstar.platform.interview.graph;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 面试阶段调度测试，固定旧 8/5/2 上限、阶段顺序、难度重置与连续两题调档行为。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class StageSchedulerTest {

    private static final String PACKAGE = "com.interviewstar.platform.interview.graph.";

    /**
     * 在测试主体前确认实现缺失以断言失败呈现，而不是反射错误。
     */
    @BeforeEach
    void requireImplementationTypes() {
        required("StageScheduler");
        try {
            Class.forName("com.interviewstar.platform.interview.model.PlannedQuestion");
        } catch (ClassNotFoundException exception) {
            Assertions.fail("缺少待实现的面试题目模型", exception);
        }
    }

    /**
     * 验证 BASIC/EXPERIENCE/DESIGN 顺序及每阶段最多 8/5/2 道，不被超量候选突破。
     */
    @Test
    void enforcesStageOrderAndEightFiveTwoLimits() throws Exception {
        List<Object> questions = new ArrayList<>();
        questions.addAll(questions("basic", 10));
        questions.addAll(questions("experience", 7));
        questions.addAll(questions("design", 3));
        Object scheduler = scheduler(questions);

        assertThat(call(scheduler, "totalToAsk")).isEqualTo(15);
        List<String> actual = new ArrayList<>();
        Object picked;
        while ((picked = call(scheduler, "next")) != null) {
            Object question = call(picked, "question");
            actual.add((String) call(question, "getType"));
        }
        assertThat(actual).hasSize(15);
        assertThat(actual.stream().filter("basic"::equals)).hasSize(8);
        assertThat(actual.stream().filter("experience"::equals)).hasSize(5);
        assertThat(actual.stream().filter("design"::equals)).hasSize(2);
        assertThat(actual.subList(0, 8)).containsOnly("basic");
        assertThat(actual.subList(8, 13)).containsOnly("experience");
        assertThat(actual.subList(13, 15)).containsOnly("design");
    }

    /**
     * 验证进入下一题型阶段时难度重置为 medium，不继承上一阶段升档结果。
     */
    @Test
    void enteringNewStageResetsDifficultyToMedium() throws Exception {
        Object scheduler = scheduler(List.of(question("basic"), question("basic"), question("experience")));

        assertThat(difficulty(scheduler)).isEqualTo("medium");
        call(scheduler, "record", new Class<?>[] {double.class}, 80D);
        assertThat(difficulty(scheduler)).isEqualTo("medium");
        call(scheduler, "record", new Class<?>[] {double.class}, 80D);
        Object experience = call(scheduler, "next");

        assertThat(call(experience, "question").getClass().getMethod("getType")
                .invoke(call(experience, "question"))).isEqualTo("experience");
        assertThat(call(experience, "difficulty")).isEqualTo("medium");
    }

    /**
     * 验证连续两次高分升档、连续两次低分降档，中间单次相反分数会清零连续计数。
     */
    @Test
    void twoConsecutiveHighOrLowScoresAdjustFollowingQuestionDifficulty() throws Exception {
        Object scheduler = scheduler(List.of(
                question("basic"), question("basic"), question("basic"), question("basic"), question("basic")));
        List<String> difficulties = new ArrayList<>();
        difficulties.add(difficulty(scheduler));
        record(scheduler, 80);
        difficulties.add(difficulty(scheduler));
        record(scheduler, 80);
        difficulties.add(difficulty(scheduler));
        record(scheduler, 10);
        difficulties.add(difficulty(scheduler));
        record(scheduler, 10);
        difficulties.add(difficulty(scheduler));

        assertThat(difficulties).containsExactly("medium", "medium", "hard", "hard", "easy");
    }

    /**
     * 记录一次分数并触发调度器状态更新。
     *
     * @param scheduler 调度器
     * @param score 分数
     * @throws Exception 反射调用失败时抛出
     */
    private void record(Object scheduler, double score) throws Exception {
        call(scheduler, "record", new Class<?>[] {double.class}, score);
    }

    /**
     * 取下一题并返回其难度。
     *
     * @param scheduler 调度器
     * @return 难度
     * @throws Exception 反射调用失败时抛出
     */
    private String difficulty(Object scheduler) throws Exception {
        return (String) call(call(scheduler, "next"), "difficulty");
    }

    /**
     * 创建使用默认阶段配置和确定性调档函数的调度器。
     *
     * @param questions 候选题
     * @return 调度器
     * @throws Exception 反射创建失败时抛出
     */
    private Object scheduler(List<Object> questions) throws Exception {
        Class<?> schedulerType = required("StageScheduler");
        Class<?> adjustType = required("StageScheduler$AdjustFunc");
        Object adjust = Proxy.newProxyInstance(adjustType.getClassLoader(), new Class<?>[] {adjustType},
                (proxy, method, arguments) -> {
                    String current = (String) arguments[0];
                    int right = (Integer) arguments[1];
                    int wrong = (Integer) arguments[2];
                    if (right >= 2) {
                        return "hard";
                    }
                    if (wrong >= 2) {
                        return "easy";
                    }
                    return current;
                });
        Constructor<?> constructor = schedulerType.getDeclaredConstructor(List.class, List.class, adjustType);
        constructor.setAccessible(true);
        java.lang.reflect.Field stages = schedulerType.getDeclaredField("DEFAULT_STAGES");
        stages.setAccessible(true);
        return constructor.newInstance(stages.get(null), questions, adjust);
    }

    /**
     * 创建指定类型的多道 medium 候选题。
     *
     * @param type 题型
     * @param count 数量
     * @return 候选题
     * @throws Exception 反射创建失败时抛出
     */
    private List<Object> questions(String type, int count) throws Exception {
        List<Object> questions = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            questions.add(question(type));
        }
        return questions;
    }

    /**
     * 创建一道完整候选题。
     *
     * @param type 题型
     * @return 候选题
     * @throws Exception 反射创建失败时抛出
     */
    private Object question(String type) throws Exception {
        Class<?> typeClass = Class.forName("com.interviewstar.platform.interview.model.PlannedQuestion");
        Object question = typeClass.getConstructor().newInstance();
        typeClass.getMethod("setContent", String.class).invoke(question, "题目-" + type);
        typeClass.getMethod("setType", String.class).invoke(question, type);
        typeClass.getMethod("setDifficulty", String.class).invoke(question, "medium");
        typeClass.getMethod("setSkills", List.class).invoke(question, List.of("Java"));
        return question;
    }

    /**
     * 调用包内或公开方法并透传业务异常。
     *
     * @param target 目标对象
     * @param name 方法名
     * @return 返回值
     * @throws Exception 调用失败时抛出
     */
    private Object call(Object target, String name) throws Exception {
        return call(target, name, new Class<?>[0]);
    }

    /**
     * 调用指定参数列表的方法。
     *
     * @param target 目标对象
     * @param name 方法名
     * @param parameterTypes 参数类型
     * @param arguments 实参
     * @return 返回值
     * @throws Exception 调用失败时抛出
     */
    private Object call(Object target, String name, Class<?>[] parameterTypes, Object... arguments) throws Exception {
        Method method = target.getClass().getDeclaredMethod(name, parameterTypes);
        method.setAccessible(true);
        try {
            return method.invoke(target, arguments);
        } catch (InvocationTargetException exception) {
            if (exception.getCause() instanceof Exception cause) {
                throw cause;
            }
            throw exception;
        }
    }

    /**
     * 加载必须存在的调度类型。
     *
     * @param simpleName 简单名
     * @return 类型
     */
    private Class<?> required(String simpleName) {
        try {
            return Class.forName(PACKAGE + simpleName);
        } catch (ClassNotFoundException exception) {
            return Assertions.fail("缺少待实现的面试调度类型: " + simpleName, exception);
        }
    }
}
