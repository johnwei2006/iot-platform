package com.iot.platform.codec.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/** 上行报文处理线程池：有界队列 + CallerRuns 背压，每条上行报文在独立 worker 中解码并执行处理链。 */
@Configuration
public class ExecutorConfig {

    public static final String UPLINK_WORKER_EXECUTOR = "uplinkWorkerExecutor";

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
}
