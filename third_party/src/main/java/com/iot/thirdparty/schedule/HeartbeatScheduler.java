package com.iot.thirdparty.schedule;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.thirdparty.mapper.ThirdEndpointMapper;
import com.iot.thirdparty.model.ThirdEndpoint;
import com.iot.thirdparty.mq.ThirdUplinkMessage;
import com.iot.thirdparty.mq.ThirdUplinkPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 在线心跳（§6.1）：每 60s 对启用的 MQTT 接入点发布一次 ONLINE 事件，
 * 维持虚拟网关 last_seen（180s 无上报即被离线扫描置 OFFLINE）。
 * 心跳 ≠ 连接活性：连接断开由 VendorMqttClientManager 的 connectionLost 发 OFFLINE。
 */
@Component
public class HeartbeatScheduler {

    private static final Logger log = LoggerFactory.getLogger(HeartbeatScheduler.class);

    private final ThirdEndpointMapper endpointMapper;
    private final ThirdUplinkPublisher publisher;

    public HeartbeatScheduler(ThirdEndpointMapper endpointMapper, ThirdUplinkPublisher publisher) {
        this.endpointMapper = endpointMapper;
        this.publisher = publisher;
    }

    @Scheduled(fixedDelayString = "#{@thirdPartyProperties.heartbeatIntervalSeconds * 1000}",
            initialDelay = 30000)
    public void heartbeat() {
        List<ThirdEndpoint> endpoints;
        try {
            endpoints = endpointMapper.selectList(Wrappers.<ThirdEndpoint>lambdaQuery()
                    .eq(ThirdEndpoint::getChannelType, ThirdEndpoint.CHANNEL_MQTT)
                    .eq(ThirdEndpoint::getStatus, ThirdEndpoint.STATUS_ENABLED)
                    .eq(ThirdEndpoint::getIsDeleted, 0));
        } catch (Exception e) {
            log.warn("heartbeat endpoint load failed: {}", e.getMessage());
            return;
        }
        for (ThirdEndpoint endpoint : endpoints) {
            if (endpoint.getGatewayCode() == null || endpoint.getGatewayCode().isEmpty()) {
                continue;
            }
            ThirdUplinkMessage event = new ThirdUplinkMessage();
            event.setGatewayCode(endpoint.getGatewayCode());
            event.setVendorCode(endpoint.getVendorCode());
            event.setEventType(ThirdUplinkMessage.EVENT_ONLINE);
            event.setTs(System.currentTimeMillis());
            publisher.publish(event);
        }
        if (!endpoints.isEmpty() && log.isDebugEnabled()) {
            log.debug("heartbeat sent for {} endpoints", endpoints.size());
        }
    }
}
