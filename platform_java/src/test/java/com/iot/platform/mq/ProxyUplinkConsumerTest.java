package com.iot.platform.mq;

import com.iot.platform.codec.config.WorkerProperties;
import com.iot.platform.codec.exception.CodecRejectException;
import com.iot.platform.codec.service.UplinkDecodeService;
import com.iot.platform.service.handler.UplinkHandler;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.nio.charset.StandardCharsets;
import java.util.Collections;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 上行消费者 ACK 语义：成功 ACK；被拒绝或 critical 失败 nack 不重入队；非 critical 失败仍 ACK。 */
public class ProxyUplinkConsumerTest {

    private ThreadPoolTaskExecutor executor;
    private UplinkDecodeService decodeService;
    private UplinkProcessingService processingService;
    private Channel channel;

    @BeforeEach
    public void setUp() {
        executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(4);
        executor.initialize();
        decodeService = mock(UplinkDecodeService.class);
        processingService = mock(UplinkProcessingService.class);
        channel = mock(Channel.class);
    }

    @AfterEach
    public void tearDown() {
        executor.shutdown();
    }

    @Test
    public void acksAfterSuccessfulProcessing() throws Exception {
        UplinkMessage up = new UplinkMessage();
        when(decodeService.decode(any(byte[].class))).thenReturn(up);

        consumer(processingService).onUplink(message("{\"gatewayId\":\"G1\"}"), channel);

        verify(channel).basicAck(7L, false);
        verify(channel, never()).basicNack(anyLong(), anyBoolean(), anyBoolean());
        verify(processingService).process(up);
    }

    @Test
    public void nacksWithoutRequeueWhenEnvelopeRejected() throws Exception {
        doThrow(new CodecRejectException("invalid uplink JSON envelope"))
                .when(decodeService).decode(any(byte[].class));

        consumer(processingService).onUplink(message("not-json"), channel);

        verify(channel).basicNack(7L, false, false);
        verify(channel, never()).basicAck(anyLong(), anyBoolean());
    }

    @Test
    public void nacksWithoutRequeueWhenCriticalStepFails() throws Exception {
        UplinkMessage up = new UplinkMessage();
        when(decodeService.decode(any(byte[].class))).thenReturn(up);
        doThrow(new IllegalStateException("db down")).when(processingService).process(up);

        consumer(processingService).onUplink(message("{}"), channel);

        verify(channel).basicNack(7L, false, false);
        verify(channel, never()).basicAck(anyLong(), anyBoolean());
    }

    @Test
    public void acksWhenOnlyNonCriticalStepFails() throws Exception {
        UplinkMessage up = new UplinkMessage();
        when(decodeService.decode(any(byte[].class))).thenReturn(up);
        UplinkHandler failing = new UplinkHandler() {
            @Override public String name() { return "side"; }
            @Override public boolean critical() { return false; }
            @Override public void handle(UplinkMessage message) { throw new IllegalStateException("redis down"); }
        };

        consumer(new UplinkProcessingService(Collections.singletonList(failing)))
                .onUplink(message("{}"), channel);

        verify(channel).basicAck(7L, false);
        verify(channel, never()).basicNack(anyLong(), anyBoolean(), anyBoolean());
    }

    @Test
    public void requeuesWhenExecutorIsShutDown() throws Exception {
        executor.shutdown();

        consumer(processingService).onUplink(message("{}"), channel);

        verify(channel).basicNack(7L, false, true);
        verify(channel, never()).basicAck(anyLong(), anyBoolean());
    }

    private ProxyUplinkConsumer consumer(UplinkProcessingService processing) {
        return new ProxyUplinkConsumer(decodeService, processing, executor, new WorkerProperties());
    }

    private Message message(String json) {
        MessageProperties props = new MessageProperties();
        props.setDeliveryTag(7L);
        return new Message(json.getBytes(StandardCharsets.UTF_8), props);
    }
}
