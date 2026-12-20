package com.iot.messagemanager.monitor;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.messagemanager.mapper.MsgDeliveryMapper;
import com.iot.messagemanager.model.MsgDelivery;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/** 统计近期失败投递，供健康检查与日志告警共用。 */
@Component
public class MessageMonitorService {

    private final MsgDeliveryMapper deliveryMapper;
    private final MessageMonitorProperties properties;

    public MessageMonitorService(MsgDeliveryMapper deliveryMapper, MessageMonitorProperties properties) {
        this.deliveryMapper = deliveryMapper;
        this.properties = properties;
    }

    public long failedCount() {
        LocalDateTime since = LocalDateTime.now().minusMinutes(windowMinutes());
        return deliveryMapper.selectCount(Wrappers.<MsgDelivery>lambdaQuery()
                .eq(MsgDelivery::getStatus, "FAILED")
                .ge(MsgDelivery::getCreatedAt, since));
    }

    public boolean isAlerting(long failedCount) {
        return failedCount >= threshold();
    }

    public int windowMinutes() {
        return Math.max(1, properties.getFailureWindowMinutes());
    }

    public long threshold() {
        return Math.max(1, properties.getFailureThreshold());
    }
}
