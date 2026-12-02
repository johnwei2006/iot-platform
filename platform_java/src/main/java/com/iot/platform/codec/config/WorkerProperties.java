package com.iot.platform.codec.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** 报文处理线程池、发布确认与设备画像缓存参数。 */
@Component
@ConfigurationProperties(prefix = "app.codec.worker")
public class WorkerProperties {

    /** 核心线程数。 */
    private int coreSize = 8;
    /** 最大线程数。 */
    private int maxSize = 32;
    /** 有界队列容量；满后 CallerRunsPolicy 在消费者线程执行，形成背压。 */
    private int queueCapacity = 1024;
    /** 空闲线程存活秒数。 */
    private int keepAliveSeconds = 60;
    /** 消费者等待 worker 完成的最长时间（毫秒）。 */
    private long awaitTimeoutMs = 60000L;
    /** 等待 RabbitMQ publisher confirm 的最长时间（毫秒）。 */
    private long confirmTimeoutMs = 10000L;
    /** DeviceProfile 内存缓存上限，超过后清空重建，避免设备数无界增长。 */
    private int profileCacheMax = 10000;

    /** 上行 handler 并行线程池核心线程数。 */
    private int handlerCoreSize = 8;
    /** 上行 handler 并行线程池最大线程数。 */
    private int handlerMaxSize = 32;
    /** 上行 handler 并行线程池有界队列容量。 */
    private int handlerQueueCapacity = 1024;
    /** 上行 handler 并行线程池空闲线程存活秒数。 */
    private int handlerKeepAliveSeconds = 60;
    /** 等待上行 handler 全部完成的最长时间（毫秒）。 */
    private long handlerAwaitTimeoutMs = 30000L;

    public int getCoreSize() { return coreSize; }
    public void setCoreSize(int coreSize) { this.coreSize = coreSize; }

    public int getMaxSize() { return maxSize; }
    public void setMaxSize(int maxSize) { this.maxSize = maxSize; }

    public int getQueueCapacity() { return queueCapacity; }
    public void setQueueCapacity(int queueCapacity) { this.queueCapacity = queueCapacity; }

    public int getKeepAliveSeconds() { return keepAliveSeconds; }
    public void setKeepAliveSeconds(int keepAliveSeconds) { this.keepAliveSeconds = keepAliveSeconds; }

    public long getAwaitTimeoutMs() { return awaitTimeoutMs; }
    public void setAwaitTimeoutMs(long awaitTimeoutMs) { this.awaitTimeoutMs = awaitTimeoutMs; }

    public long getConfirmTimeoutMs() { return confirmTimeoutMs; }
    public void setConfirmTimeoutMs(long confirmTimeoutMs) { this.confirmTimeoutMs = confirmTimeoutMs; }

    public int getProfileCacheMax() { return profileCacheMax; }
    public void setProfileCacheMax(int profileCacheMax) { this.profileCacheMax = profileCacheMax; }

    public int getHandlerCoreSize() { return handlerCoreSize; }
    public void setHandlerCoreSize(int handlerCoreSize) { this.handlerCoreSize = handlerCoreSize; }

    public int getHandlerMaxSize() { return handlerMaxSize; }
    public void setHandlerMaxSize(int handlerMaxSize) { this.handlerMaxSize = handlerMaxSize; }

    public int getHandlerQueueCapacity() { return handlerQueueCapacity; }
    public void setHandlerQueueCapacity(int handlerQueueCapacity) { this.handlerQueueCapacity = handlerQueueCapacity; }

    public int getHandlerKeepAliveSeconds() { return handlerKeepAliveSeconds; }
    public void setHandlerKeepAliveSeconds(int handlerKeepAliveSeconds) { this.handlerKeepAliveSeconds = handlerKeepAliveSeconds; }

    public long getHandlerAwaitTimeoutMs() { return handlerAwaitTimeoutMs; }
    public void setHandlerAwaitTimeoutMs(long handlerAwaitTimeoutMs) { this.handlerAwaitTimeoutMs = handlerAwaitTimeoutMs; }
}
