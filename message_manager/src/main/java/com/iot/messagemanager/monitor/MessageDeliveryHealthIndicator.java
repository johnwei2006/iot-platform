package com.iot.messagemanager.monitor;

import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

/** 近期失败投递超阈值时 actuator health 返回 DOWN。 */
@Component
public class MessageDeliveryHealthIndicator implements HealthIndicator {

    private final MessageMonitorService monitorService;

    public MessageDeliveryHealthIndicator(MessageMonitorService monitorService) {
        this.monitorService = monitorService;
    }

    @Override
    public Health health() {
        try {
            long failed = monitorService.failedCount();
            Health.Builder builder = monitorService.isAlerting(failed) ? Health.down() : Health.up();
            return builder
                    .withDetail("failedDeliveries", failed)
                    .withDetail("windowMinutes", monitorService.windowMinutes())
                    .withDetail("threshold", monitorService.threshold())
                    .build();
        } catch (Exception e) {
            return Health.down(e).build();
        }
    }
}
