package com.iot.platform.mq;

import com.iot.platform.codec.config.ExecutorConfig;
import com.iot.platform.codec.config.WorkerProperties;
import com.iot.platform.service.handler.UplinkHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/**
 * 上行队列处理层：并行执行所有 {@link UplinkHandler}，统一记录步骤、耗时与失败。
 *
 * <p>消费边界与编排由 {@link ProxyUplinkConsumer} 负责（直接消费 proxy.uplink、进程内解码），
 * 业务处理由 {@code service.handler} 包的处理器完成。处理器不保证执行顺序：
 * {@code critical()} 为 true 的步骤失败会在所有任务结束后抛出，由消费者 nack 进死信队列；
 * 非关键步骤失败只告警降级，保证 ACK 成功。新增上行处理步骤只需新增一个 UplinkHandler Bean。
 */
@Service
public class UplinkProcessingService {

    private static final Logger log = LoggerFactory.getLogger(UplinkProcessingService.class);
    private static final long DEFAULT_HANDLER_AWAIT_TIMEOUT_MS = 30000L;

    private final List<UplinkHandler> handlers;
    private final Executor executor;
    private final long handlerAwaitTimeoutMs;

    @Autowired
    public UplinkProcessingService(ObjectProvider<UplinkHandler> provider,
                                   @Qualifier(ExecutorConfig.UPLINK_HANDLER_EXECUTOR) ThreadPoolTaskExecutor executor,
                                   WorkerProperties properties) {
        this(provider == null ? Collections.<UplinkHandler>emptyList()
                        : provider.stream().collect(Collectors.<UplinkHandler>toList()),
                executor, properties == null ? DEFAULT_HANDLER_AWAIT_TIMEOUT_MS : properties.getHandlerAwaitTimeoutMs());
    }

    /** 确定性构造器，供单元测试使用；生产环境由 Spring 构造器注入独立 handler 线程池。 */
    public UplinkProcessingService(List<UplinkHandler> handlers) {
        this(handlers, Runnable::run, DEFAULT_HANDLER_AWAIT_TIMEOUT_MS);
    }

    public UplinkProcessingService(List<UplinkHandler> handlers, Executor executor) {
        this(handlers, executor, DEFAULT_HANDLER_AWAIT_TIMEOUT_MS);
    }

    public UplinkProcessingService(List<UplinkHandler> handlers, Executor executor, long handlerAwaitTimeoutMs) {
        this.handlers = handlers == null
                ? Collections.<UplinkHandler>emptyList()
                : new ArrayList<UplinkHandler>(handlers);
        this.executor = executor == null ? Runnable::run : executor;
        this.handlerAwaitTimeoutMs = handlerAwaitTimeoutMs > 0
                ? handlerAwaitTimeoutMs : DEFAULT_HANDLER_AWAIT_TIMEOUT_MS;
    }

    public void process(UplinkMessage message) {
        if (handlers.isEmpty()) {
            return;
        }

        List<CompletableFuture<Void>> futures = new ArrayList<CompletableFuture<Void>>(handlers.size());
        AtomicReference<RuntimeException> criticalFailure = new AtomicReference<RuntimeException>();
        try {
            for (final UplinkHandler handler : handlers) {
                if (handler == null) {
                    continue;
                }
                futures.add(CompletableFuture.runAsync(
                        () -> runHandler(handler, message, criticalFailure), executor));
            }
        } catch (RuntimeException e) {
            cancelAll(futures);
            throw new RuntimeException("failed to submit uplink handlers", e);
        }

        try {
            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]))
                    .get(handlerAwaitTimeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            cancelAll(futures);
            throw new RuntimeException("interrupted while waiting uplink handlers", e);
        } catch (TimeoutException e) {
            cancelAll(futures);
            throw new RuntimeException("uplink handler chain timeout after " + handlerAwaitTimeoutMs + "ms", e);
        } catch (ExecutionException e) {
            cancelAll(futures);
            Throwable cause = e.getCause() == null ? e : e.getCause();
            throw cause instanceof RuntimeException
                    ? (RuntimeException) cause : new RuntimeException(cause);
        }

        RuntimeException failure = criticalFailure.get();
        if (failure != null) {
            throw failure;
        }
    }

    private void runHandler(UplinkHandler handler, UplinkMessage message,
                            AtomicReference<RuntimeException> criticalFailure) {
        long start = System.currentTimeMillis();
        try {
            handler.handle(message);
            log.debug("uplink step ok: step={} deviceId={} serviceType={} costMs={}",
                    handler.name(), deviceId(message), serviceType(message),
                    System.currentTimeMillis() - start);
        } catch (Exception e) {
            long cost = System.currentTimeMillis() - start;
            if (handler.critical()) {
                log.error("uplink critical step failed: step={} deviceId={} serviceType={} costMs={} reason={}",
                        handler.name(), deviceId(message), serviceType(message), cost, e.getMessage(), e);
                criticalFailure.compareAndSet(null,
                        e instanceof RuntimeException ? (RuntimeException) e : new RuntimeException(e));
            } else {
                log.warn("uplink side step failed (degraded, uplink unaffected): step={} deviceId={} "
                                + "serviceType={} costMs={} reason={}",
                        handler.name(), deviceId(message), serviceType(message), cost, e.getMessage());
            }
        }
    }

    private void cancelAll(List<CompletableFuture<Void>> futures) {
        for (CompletableFuture<Void> future : futures) {
            future.cancel(true);
        }
    }

    private String deviceId(UplinkMessage message) {
        return message == null || message.getGatewayId() == null ? "-" : message.getGatewayId();
    }

    private int serviceType(UplinkMessage message) {
        return message == null ? -1 : message.getServiceType();
    }

    public List<UplinkHandler> handlers() {
        return Collections.unmodifiableList(handlers);
    }
}
