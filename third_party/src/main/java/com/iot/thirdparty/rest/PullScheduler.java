package com.iot.thirdparty.rest;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.thirdparty.config.ThirdPartyProperties;
import com.iot.thirdparty.convert.PayloadConverter;
import com.iot.thirdparty.mapper.ThirdEndpointMapper;
import com.iot.thirdparty.model.ThirdEndpoint;
import com.iot.thirdparty.mq.ThirdUplinkMessage;
import com.iot.thirdparty.mq.ThirdUplinkPublisher;
import com.iot.thirdparty.provision.DeviceProvisioner;
import com.iot.thirdparty.spi.DeviceSnapshot;
import com.iot.thirdparty.spi.VendorPullAdapter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * REST PULL 调度：按 endpoint 间隔拉取厂商设备状态 → 自动建档 → 指标转换 → third.uplink。
 * 拉取成功刷新网关 ONLINE；连续失败达到阈值（默认 3）发 OFFLINE。
 */
@Component
public class PullScheduler {

    private static final Logger log = LoggerFactory.getLogger(PullScheduler.class);

    private final ThirdEndpointMapper endpointMapper;
    private final List<VendorPullAdapter> adapters;
    private final VendorRestClient client;
    private final DeviceProvisioner provisioner;
    private final PayloadConverter converter;
    private final ThirdUplinkPublisher publisher;
    private final ThirdPartyProperties properties;
    private final Map<String, Integer> failures = new HashMap<>();

    public PullScheduler(ThirdEndpointMapper endpointMapper, List<VendorPullAdapter> adapters,
                         VendorRestClient client, DeviceProvisioner provisioner,
                         PayloadConverter converter, ThirdUplinkPublisher publisher,
                         ThirdPartyProperties properties) {
        this.endpointMapper = endpointMapper;
        this.adapters = adapters;
        this.client = client;
        this.provisioner = provisioner;
        this.converter = converter;
        this.publisher = publisher;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "#{@thirdPartyProperties.pullIntervalSeconds * 1000}",
            initialDelay = 20000)
    public void poll() {
        List<ThirdEndpoint> endpoints;
        try {
            endpoints = endpointMapper.selectList(Wrappers.<ThirdEndpoint>lambdaQuery()
                    .eq(ThirdEndpoint::getChannelType, ThirdEndpoint.CHANNEL_REST)
                    .eq(ThirdEndpoint::getDirection, "PULL")
                    .eq(ThirdEndpoint::getStatus, ThirdEndpoint.STATUS_ENABLED)
                    .eq(ThirdEndpoint::getIsDeleted, 0));
        } catch (Exception e) {
            log.warn("pull endpoints load failed: {}", e.getMessage());
            return;
        }
        for (ThirdEndpoint endpoint : endpoints) {
            VendorPullAdapter adapter = adapters.stream()
                    .filter(a -> a.vendorCode().equalsIgnoreCase(endpoint.getVendorCode()))
                    .findFirst().orElse(null);
            if (adapter == null) {
                log.debug("no pull adapter for vendor {}", endpoint.getVendorCode());
                continue;
            }
            try {
                List<DeviceSnapshot> devices = adapter.pull(endpoint, client);
                long ts = System.currentTimeMillis();
                for (DeviceSnapshot device : devices) {
                    com.iot.thirdparty.model.ThirdDeviceMapping mapping = provisioner.ensure(endpoint, device);
                    for (ThirdUplinkMessage message : converter.convert(endpoint.getVendorCode(),
                            device.getExternalDeviceId(), ts, device.getMetrics())) {
                        publisher.publish(message);
                    }
                    if (device.getOnline() != null) {
                        publisher.publish(event(endpoint, device, mapping.getCollectNodeCode(),
                                device.getOnline() ? ThirdUplinkMessage.EVENT_ONLINE
                                        : ThirdUplinkMessage.EVENT_OFFLINE));
                    }
                }
                failures.put(endpoint.getId(), 0);
                publisher.publish(gatewayEvent(endpoint, ThirdUplinkMessage.EVENT_ONLINE));
                log.info("vendor poll ok: vendor={} devices={}", endpoint.getVendorCode(), devices.size());
            } catch (Exception e) {
                int count = failures.merge(endpoint.getId(), 1, Integer::sum);
                log.error("vendor poll failed: vendor={} consecutive={} reason={}",
                        endpoint.getVendorCode(), count, e.getMessage());
                if (count >= properties.getPollFailureThreshold()) {
                    publisher.publish(gatewayEvent(endpoint, ThirdUplinkMessage.EVENT_OFFLINE));
                }
            }
        }
    }

    private static ThirdUplinkMessage event(ThirdEndpoint endpoint, DeviceSnapshot device,
                                            String nodeCode, String type) {
        ThirdUplinkMessage event = new ThirdUplinkMessage();
        event.setGatewayCode(endpoint.getGatewayCode());
        event.setVendorCode(endpoint.getVendorCode());
        event.setExternalDeviceId(device.getExternalDeviceId());
        event.setNodeCode(nodeCode);
        event.setEventType(type);
        event.setTs(System.currentTimeMillis());
        return event;
    }

    private static ThirdUplinkMessage gatewayEvent(ThirdEndpoint endpoint, String type) {
        ThirdUplinkMessage event = new ThirdUplinkMessage();
        event.setGatewayCode(endpoint.getGatewayCode());
        event.setVendorCode(endpoint.getVendorCode());
        event.setEventType(type);
        event.setTs(System.currentTimeMillis());
        return event;
    }
}
