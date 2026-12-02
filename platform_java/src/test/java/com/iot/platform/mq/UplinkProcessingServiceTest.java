package com.iot.platform.mq;

import com.iot.platform.service.handler.UplinkHandler;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class UplinkProcessingServiceTest {

    @Test
    public void invokesAllHandlers() {
        UplinkHandler first = handler("first", false);
        UplinkHandler second = handler("second", false);
        UplinkProcessingService service = new UplinkProcessingService(Arrays.asList(first, second));
        UplinkMessage up = new UplinkMessage();

        service.process(up);

        verify(first).handle(up);
        verify(second).handle(up);
    }

    @Test
    public void criticalFailurePropagatesAfterAllHandlersFinish() {
        UplinkHandler critical = handler("critical", true);
        doThrow(new RuntimeException("db down")).when(critical).handle(any(UplinkMessage.class));
        UplinkHandler next = handler("next", false);
        UplinkProcessingService service =
                new UplinkProcessingService(Arrays.asList(critical, next));

        try {
            service.process(new UplinkMessage());
            fail("critical failure should propagate");
        } catch (RuntimeException e) {
            assertEquals("db down", e.getMessage());
        }
        verify(next).handle(any(UplinkMessage.class));
    }

    @Test
    public void sideFailureIsSwallowedAndChainContinues() {
        UplinkHandler side = handler("side", false);
        doThrow(new IllegalStateException("redis down")).when(side).handle(any(UplinkMessage.class));
        UplinkHandler next = handler("next", true);
        UplinkProcessingService service =
                new UplinkProcessingService(Arrays.asList(side, next));

        service.process(new UplinkMessage());

        verify(next).handle(any(UplinkMessage.class));
    }

    @Test
    public void emptyHandlerListIsNoOp() {
        new UplinkProcessingService(Collections.<UplinkHandler>emptyList())
                .process(new UplinkMessage());
    }

    @Test
    public void runsHandlersInParallel() {
        final CountDownLatch latch = new CountDownLatch(2);
        UplinkHandler first = handler("first", false);
        UplinkHandler second = handler("second", false);
        doAnswer(invocation -> {
            latch.countDown();
            latch.await(2, TimeUnit.SECONDS);
            return null;
        }).when(first).handle(any(UplinkMessage.class));
        doAnswer(invocation -> {
            latch.countDown();
            latch.await(2, TimeUnit.SECONDS);
            return null;
        }).when(second).handle(any(UplinkMessage.class));

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            UplinkProcessingService service =
                    new UplinkProcessingService(Arrays.asList(first, second), pool);
            long start = System.currentTimeMillis();
            service.process(new UplinkMessage());
            long cost = System.currentTimeMillis() - start;

            assertTrue(cost < 1500L, "handlers should run in parallel, costMs=" + cost);
            verify(first).handle(any(UplinkMessage.class));
            verify(second).handle(any(UplinkMessage.class));
        } finally {
            pool.shutdownNow();
        }
    }

    private UplinkHandler handler(String name, boolean critical) {
        UplinkHandler handler = mock(UplinkHandler.class);
        when(handler.name()).thenReturn(name);
        when(handler.critical()).thenReturn(critical);
        return handler;
    }
}
