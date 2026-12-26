package com.interviewstar.content.metrics;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.ThreadPoolExecutor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Content 服务指标组件，登记有界导入线程池的活动线程与排队任务数量。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Component
@RequiredArgsConstructor
public class ContentMetrics {

    private final MeterRegistry registry;

    /**
     * 绑定有界导入执行器，登记活动线程和排队任务数量。
     *
     * @param executor 导入线程池
     */
    public void bindImportExecutor(ThreadPoolExecutor executor) {
        if (registry.find("interviewstar.import.active").gauge() == null) {
            Gauge.builder("interviewstar.import.active", executor, ThreadPoolExecutor::getActiveCount)
                    .description("正在执行导入任务的线程数")
                    .register(registry);
        }
        if (registry.find("interviewstar.import.queued").gauge() == null) {
            Gauge.builder("interviewstar.import.queued", executor, pool -> pool.getQueue().size())
                    .description("导入执行器排队任务数")
                    .register(registry);
        }
    }
}
