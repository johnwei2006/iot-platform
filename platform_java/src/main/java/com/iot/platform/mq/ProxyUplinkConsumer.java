package com.iot.platform.mq;

import com.iot.platform.codec.config.ExecutorConfig;
import com.iot.platform.codec.config.WorkerProperties;
import com.iot.platform.codec.mq.AckConsumerSupport;
import com.iot.platform.codec.service.UplinkDecodeService;
import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Base64;

/**
 * 上行 MQ 入口（原 dtm UplinkConsumer 与平台 UplinkMessageListener 合并）：
 * proxy.uplink -> 线程池 -> 进程内解码 -> UplinkProcessingService 处理链 -> ACK。
 *
 * <p>手动 ACK：处理链 critical 步骤失败或信封被拒绝时 nack（不重入队）进 DLQ；
 * 非关键步骤失败只告警并照常 ACK。相比原先 dtm 再发一跳 MQ，少一次序列化与网络往返。
 */
@Component
public class ProxyUplinkConsumer extends AckConsumerSupport {

    private static final Logger log = LoggerFactory.getLogger(ProxyUplinkConsumer.class);

    private final UplinkDecodeService decodeService;
    private final UplinkProcessingService processingService;

    @Autowired
    public ProxyUplinkConsumer(UplinkDecodeService decodeService,
                                UplinkProcessingService processingService,
                                @Qualifier(ExecutorConfig.UPLINK_WORKER_EXECUTOR) ThreadPoolTaskExecutor executor,
                                WorkerProperties properties) {
        super(executor, properties);
        this.decodeService = decodeService;
        this.processingService = processingService;
    }

    @RabbitListener(queues = "${app.mq.proxy-uplink}")
    public void onUplink(Message message, Channel channel) throws IOException {
        execute(message, channel, () -> {
            UplinkMessage up = decodeService.decode(message.getBody());
            logUplink(up, message.getBody().length);
            processingService.process(up);
            return up;
        }, "uplink");
    }

    /** 平台侧入口日志对齐 ProxyTcp 的报文字段；Message size 为 MQ JSON 信封长度。 */
    private void logUplink(UplinkMessage up, int envelopeSize) {
        if (!log.isInfoEnabled()) {
            return;
        }
        log.info("Received uplink from platform MQ\n"
                        + "Gateway Id      : {}\n"
                        + "Node    Id      : {}\n"
                        + "Service type    : {}\n"
                        + "Service version : {}\n"
                        + "Message Id      : {}\n"
                        + "Event   Id      : {}\n"
                        + "Message size    : {}\n"
                        + "ServiceData size: {}\n"
                        + "ServiceData     : {}\n"
                        + "Protocol        : {}\n"
                        + "Decode status   : {}\n"
                        + "Transaction type: {}",
                text(up.getGatewayId()), text(up.getNodeId()), up.getServiceType(), up.getServiceVersion(),
                up.getMessageId(), up.getEventId(), envelopeSize, serviceDataSize(up.getServiceData()),
                abbreviate(up.getServiceData(), 256),
                text(up.getProtocolName()), text(up.getDecodeStatus()), text(up.getTransactionType()));
        if (log.isDebugEnabled()) {
            log.debug("uplink decoded fields: {}",
                    abbreviate(up.getServiceDataDecoded() == null ? null : up.getServiceDataDecoded().toString(), 2048));
        }
    }

    private static int serviceDataSize(String base64) {
        if (base64 == null || base64.isEmpty()) {
            return 0;
        }
        try {
            return Base64.getDecoder().decode(base64).length;
        } catch (IllegalArgumentException e) {
            return -1;
        }
    }

    private static String text(String value) {
        return value == null || value.isEmpty() ? "-" : value;
    }

    private static String abbreviate(String value, int max) {
        if (value == null) {
            return "-";
        }
        if (value.length() <= max) {
            return value;
        }
        return value.substring(0, max) + "...(" + value.length() + " chars)";
    }
}
