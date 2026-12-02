package com.iot.platform.codec.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/** 上行报文处理线程池：外层 worker 负责解码，独立 handler 池并行执行处理链，均使用有界队列 + CallerRuns 背压。 */
@Configuration
public class ExecutorConfig {

    public static final String UPLINK_WORKER_EXECUTOR = "uplinkWorkerExecutor";
    public static final String UPLINK_HANDLER_EXECUTOR = "uplinkHandlerExecutor";

    @Bean(name = UPLINK_WORKER_EXECUTOR)
    public ThreadPoolTaskExecutor uplinkWorkerExecutor(WorkerProperties properties) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(properties.getCoreSize());
        executor.setMaxPoolSize(properties.getMaxSize());
        executor.setQueueCapacity(properties.getQueueCapacity());
        executor.setKeepAliveSeconds(properties.getKeepAliveSeconds());
        executor.setThreadNamePrefix("uplink-worker-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        return executor;
    }

    /** 上行处理链内部并行执行各 handler 的线程池，与外层 worker 隔离，避免嵌套提交造成饥饿。 */
    @Bean(name = UPLINK_HANDLER_EXECUTOR)
    public ThreadPoolTaskExecutor uplinkHandlerExecutor(WorkerProperties properties) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(properties.getHandlerCoreSize());
        executor.setMaxPoolSize(properties.getHandlerMaxSize());
        executor.setQueueCapacity(properties.getHandlerQueueCapacity());
        executor.setKeepAliveSeconds(properties.getHandlerKeepAliveSeconds());
        executor.setThreadNamePrefix("uplink-handler-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        return executor;
    }
}
