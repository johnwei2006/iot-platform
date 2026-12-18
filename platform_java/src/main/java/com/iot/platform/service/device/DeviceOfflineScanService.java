package com.iot.platform.service.device;

import com.iot.platform.model.Gateway;
import com.iot.platform.repository.device.DeviceCtrlRepository;
import com.iot.platform.repository.gateway.GatewayRepository;
import com.iot.platform.repository.node.NodeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 在线状态兜底扫描：TCP 断链事件是网关 OFFLINE 的主通道，本扫描只兜底
 * 漏报断链事件（进程崩溃、网络骤断等）的网关，并级联其下节点与控制设备。
 *
 * 级联规则：
 * 1. 网关：status=ONLINE 且 last_seen 超过 gateway-offline-seconds → OFFLINE；
 * 2. 节点：所属网关已 OFFLINE，或 last_report_time 超过 node-offline-seconds/为空 → online=0；
 * 3. 控制设备：跟随节点，节点离线则其下在线设备置离线。
 */
@Component
public class DeviceOfflineScanService {

    private static final Logger log = LoggerFactory.getLogger(DeviceOfflineScanService.class);

    private final GatewayRepository gatewayRepository;
    private final NodeRepository nodeRepository;
    private final DeviceCtrlRepository deviceCtrlRepository;

    @Value("${realtime.offline-scan.enabled:true}")
    private boolean enabled;

    @Value("${realtime.offline-scan.gateway-offline-seconds:180}")
    private long gatewayOfflineSeconds;

    @Value("${realtime.offline-scan.node-offline-seconds:300}")
    private long nodeOfflineSeconds;

    @Autowired
    public DeviceOfflineScanService(GatewayRepository gatewayRepository,
                                    NodeRepository nodeRepository,
                                    DeviceCtrlRepository deviceCtrlRepository) {
        this.gatewayRepository = gatewayRepository;
        this.nodeRepository = nodeRepository;
        this.deviceCtrlRepository = deviceCtrlRepository;
    }

    @Scheduled(fixedDelayString = "${realtime.offline-scan.interval-seconds:60}000",
            initialDelayString = "${realtime.offline-scan.initial-delay-millis:30000}")
    public void scan() {
        if (!enabled) {
            return;
        }
        try {
            doScan();
        } catch (Exception e) {
            log.warn("offline scan failed: {}", e.getMessage());
        }
    }

    void doScan() {
        Date now = new Date();
        int changed = 0;

        // 1. 网关超时置离线
        int gatewayOff = gatewayRepository.markOfflineStale(
                new Date(now.getTime() - gatewayOfflineSeconds * 1000L));
        changed += gatewayOff;

        // 2. 已离线网关级联其下节点
        Set<String> offlineGatewayCodes = new HashSet<String>();
        for (Gateway gateway : gatewayRepository.findByStatus("OFFLINE")) {
            if (gateway.getDeviceId() != null && !gateway.getDeviceId().isBlank()) {
                offlineGatewayCodes.add(gateway.getDeviceId());
            }
        }
        int nodeOffByGateway = nodeRepository.markOfflineByGatewayCodes(offlineGatewayCodes);
        changed += nodeOffByGateway;

        // 3. 节点自身上报超时（或从未上报）置离线
        int nodeOffStale = nodeRepository.markOfflineStale(
                new Date(now.getTime() - nodeOfflineSeconds * 1000L));
        changed += nodeOffStale;

        // 4. 离线节点级联其下控制设备
        List<String> offlineNodeCodes = nodeRepository.findOfflineNodeCodes();
        int deviceOff = deviceCtrlRepository.markOfflineByNodeCodes(
                offlineNodeCodes.isEmpty() ? List.of() : new ArrayList<>(offlineNodeCodes));
        changed += deviceOff;

        if (changed > 0) {
            log.info("offline scan done: gatewayOff={} nodeOffByGateway={} nodeOffStale={} "
                            + "deviceOff={} offlineGateways={} offlineNodes={}",
                    gatewayOff, nodeOffByGateway, nodeOffStale, deviceOff,
                    offlineGatewayCodes.size(), offlineNodeCodes.size());
        }
    }
}
