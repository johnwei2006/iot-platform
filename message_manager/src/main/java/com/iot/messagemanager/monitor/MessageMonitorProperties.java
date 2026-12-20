package com.iot.messagemanager.monitor;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** 投递失败监控阈值。 */
@Data
@Component
@ConfigurationProperties(prefix = "message.monitor")
public class MessageMonitorProperties {

    /** 统计窗口（分钟）。 */
    private int failureWindowMinutes = 10;

    /** 窗口内失败投递数达到该值触发 DOWN 与告警日志。 */
    private long failureThreshold = 5;

    /** 定时检查间隔（毫秒）。 */
    private long pollMs = 60000;
}
