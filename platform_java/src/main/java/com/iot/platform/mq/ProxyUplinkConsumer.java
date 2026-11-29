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
            log.info("ingested uplink from {} serviceType={} protocol={} decodeStatus={} transactionType={}",
                    up.getDeviceId(), up.getServiceType(),
                    up.getProtocolName() == null ? "-" : up.getProtocolName(),
                    up.getDecodeStatus() == null ? "-" : up.getDecodeStatus(),
                    up.getTransactionType() == null ? "-" : up.getTransactionType());
            processingService.process(up);
            return up;
        }, "uplink");
    }
}
