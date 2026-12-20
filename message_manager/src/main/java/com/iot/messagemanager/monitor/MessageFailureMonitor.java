package com.iot.messagemanager.monitor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 定时检查失败投递并输出告警日志。 */
@Component
public class MessageFailureMonitor {

    private static final Logger log = LoggerFactory.getLogger(MessageFailureMonitor.class);

    private final MessageMonitorService monitorService;

    public MessageFailureMonitor(MessageMonitorService monitorService) {
        this.monitorService = monitorService;
    }

    @Scheduled(fixedDelayString = "${message.monitor.poll-ms:60000}")
    public void check() {
        try {
            long failed = monitorService.failedCount();
            if (monitorService.isAlerting(failed)) {
                log.warn("[message-monitor] failed deliveries={} in last {}min, threshold={}",
                        failed, monitorService.windowMinutes(), monitorService.threshold());
            }
        } catch (Exception e) {
            log.error("[message-monitor] failed to check delivery status", e);
        }
    }
}
