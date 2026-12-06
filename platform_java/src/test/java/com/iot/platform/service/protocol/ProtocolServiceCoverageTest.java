package com.iot.platform.service.protocol;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.service.device.DeviceConfigProtocolService;
import com.iot.platform.service.device.DeviceConfigQueryProtocolService;
import com.iot.platform.service.device.DeviceConfigReportProtocolService;
import com.iot.platform.service.device.DeviceConfigResponseProtocolService;
import com.iot.platform.service.device.DeviceControlBatchProtocolService;
import com.iot.platform.service.device.DeviceControlBatchResponseProtocolService;
import com.iot.platform.service.device.DeviceControlProtocolService;
import com.iot.platform.service.device.DeviceControlResponseProtocolService;
import com.iot.platform.service.device.DeviceStatusQueryProtocolService;
import com.iot.platform.service.gateway.GatewayConfigProtocolService;
import com.iot.platform.service.gateway.GatewayConfigQueryProtocolService;
import com.iot.platform.service.gateway.GatewayConfigReportProtocolService;
import com.iot.platform.service.gateway.GatewayConfigResponseProtocolService;
import com.iot.platform.service.gateway.GatewayGnssProtocolService;
import com.iot.platform.service.gateway.GatewayHeartBeatProtocolService;
import com.iot.platform.service.gateway.GatewayInfoQueryProtocolService;
import com.iot.platform.service.gateway.GatewayInfoReportProtocolService;
import com.iot.platform.service.gateway.GatewayRebootProtocolService;
import com.iot.platform.service.gateway.GatewayTimeSyncRequestProtocolService;
import com.iot.platform.service.gateway.GatewayTimeSyncResponseProtocolService;
import com.iot.platform.service.gateway.GatewayUpgradeProtocolService;
import com.iot.platform.service.gateway.GatewayUpgradeStatusProtocolService;
import com.iot.platform.service.node.NodeConfigProtocolService;
import com.iot.platform.service.node.NodeConfigQueryProtocolService;
import com.iot.platform.service.node.NodeConfigReportProtocolService;
import com.iot.platform.service.node.NodeConfigResponseProtocolService;
import com.iot.platform.service.node.SensorConfigProtocolService;
import com.iot.platform.service.node.SensorConfigQueryProtocolService;
import com.iot.platform.service.node.SensorConfigReportProtocolService;
import com.iot.platform.service.node.SensorConfigResponseProtocolService;
import com.iot.platform.service.node.SensorDataReportProtocolService;
import com.iot.platform.service.node.SensorDataUploadNoticeProtocolService;
import com.iot.platform.service.task.TaskConfigProtocolService;
import com.iot.platform.service.task.TaskConfigQueryProtocolService;
import com.iot.platform.service.task.TaskConfigReportProtocolService;
import com.iot.platform.service.task.TaskConfigResponseProtocolService;
import com.iot.platform.service.task.TaskListProtocolService;
import com.iot.platform.service.task.TaskListResponseProtocolService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/** 断言 38 个协议各有且仅有一个协议 service，并且方向正确。 */
public class ProtocolServiceCoverageTest {

    @Test
    public void everyServiceTypeHasExactlyOneProtocolService() throws Exception {
        Map<ServiceType, Class<? extends ProtocolService>> expected = expectedServices();
        assertEquals(38, expected.size());

        Set<Class<?>> actual = scanProtocolServices();
        assertEquals(new HashSet<Class<?>>(expected.values()), actual,
                "协议 service 类集合与协议清单不一致");

        Set<ServiceType> seen = new HashSet<ServiceType>();
        int downlink = 0;
        int uplink = 0;
        for (Map.Entry<ServiceType, Class<? extends ProtocolService>> e : expected.entrySet()) {
            ProtocolService service = instantiate(e.getValue());
            assertEquals(e.getKey(), service.serviceType(), e.getValue().getSimpleName());
            boolean isDownlink = service instanceof DownlinkProtocolService;
            boolean isUplink = service instanceof UplinkProtocolService;
            assertTrue(isDownlink ^ isUplink, e.getValue().getSimpleName() + " 必须且只能是一种方向");
            assertEquals(e.getKey().getDirection().startsWith("downlink"), isDownlink,
                    e.getValue().getSimpleName() + " 方向与 schema 不一致");
            if (isDownlink) {
                downlink++;
            } else {
                uplink++;
            }
            seen.add(service.serviceType());
        }
        assertEquals(expected.keySet(), seen);
        assertEquals(19, downlink);
        assertEquals(19, uplink);
    }

    private Set<Class<?>> scanProtocolServices() throws Exception {
        ClassPathScanningCandidateComponentProvider scanner =
                new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AssignableTypeFilter(ProtocolService.class));
        Set<Class<?>> result = new HashSet<Class<?>>();
        for (String pkg : Arrays.asList("com.iot.platform.service.gateway",
                "com.iot.platform.service.node", "com.iot.platform.service.device",
                "com.iot.platform.service.task")) {
            for (BeanDefinition definition : scanner.findCandidateComponents(pkg)) {
                Class<?> type = Class.forName(definition.getBeanClassName());
                if (!Modifier.isAbstract(type.getModifiers())
                        && !Modifier.isInterface(type.getModifiers())) {
                    result.add(type);
                }
            }
        }
        return result;
    }

    private ProtocolService instantiate(Class<? extends ProtocolService> type) throws Exception {
        Constructor<?> constructor = type.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        Class<?>[] parameterTypes = constructor.getParameterTypes();
        Object[] args = new Object[parameterTypes.length];
        for (int i = 0; i < parameterTypes.length; i++) {
            args[i] = mock(parameterTypes[i]);
        }
        return (ProtocolService) constructor.newInstance(args);
    }

    private Map<ServiceType, Class<? extends ProtocolService>> expectedServices() {
        Map<ServiceType, Class<? extends ProtocolService>> map =
                new LinkedHashMap<ServiceType, Class<? extends ProtocolService>>();
        add(map, ServiceType.GATEWAY_HEART_BEAT, GatewayHeartBeatProtocolService.class);
        add(map, ServiceType.GATEWAY_TIME_SYNC_RESPONSE, GatewayTimeSyncResponseProtocolService.class);
        add(map, ServiceType.GATEWAY_TIME_SYNC_REQUEST, GatewayTimeSyncRequestProtocolService.class);
        add(map, ServiceType.GATEWAY_INFO_QUERY, GatewayInfoQueryProtocolService.class);
        add(map, ServiceType.GATEWAY_INFO_REPORT, GatewayInfoReportProtocolService.class);
        add(map, ServiceType.GATEWAY_CONFIG_QUERY, GatewayConfigQueryProtocolService.class);
        add(map, ServiceType.GATEWAY_CONFIG_REPORT, GatewayConfigReportProtocolService.class);
        add(map, ServiceType.GATEWAY_CONFIG, GatewayConfigProtocolService.class);
        add(map, ServiceType.GATEWAY_CONFIG_RESPONSE, GatewayConfigResponseProtocolService.class);
        add(map, ServiceType.GATEWAY_CONFIG_NODE_QUERY, NodeConfigQueryProtocolService.class);
        add(map, ServiceType.GATEWAY_CONFIG_NODE_REPORT, NodeConfigReportProtocolService.class);
        add(map, ServiceType.GATEWAY_CONFIG_NODE, NodeConfigProtocolService.class);
        add(map, ServiceType.GATEWAY_CONFIG_NODE_RESPONSE, NodeConfigResponseProtocolService.class);
        add(map, ServiceType.GATEWAY_CONFIG_SENSOR_QUERY, SensorConfigQueryProtocolService.class);
        add(map, ServiceType.GATEWAY_CONFIG_SENSOR_REPORT, SensorConfigReportProtocolService.class);
        add(map, ServiceType.GATEWAY_CONFIG_SENSOR, SensorConfigProtocolService.class);
        add(map, ServiceType.GATEWAY_CONFIG_SENSOR_RESPONSE, SensorConfigResponseProtocolService.class);
        add(map, ServiceType.GATEWAY_CONFIG_DEVICE_QUERY, DeviceConfigQueryProtocolService.class);
        add(map, ServiceType.GATEWAY_CONFIG_DEVICE_REPORT, DeviceConfigReportProtocolService.class);
        add(map, ServiceType.GATEWAY_CONFIG_DEVICE, DeviceConfigProtocolService.class);
        add(map, ServiceType.GATEWAY_CONFIG_DEVICE_RESPONSE, DeviceConfigResponseProtocolService.class);
        add(map, ServiceType.GATEWAY_SENSOR_DATA_UPLOAD_NOTICE, SensorDataUploadNoticeProtocolService.class);
        add(map, ServiceType.GATEWAY_SENSOR_DATA_REPORT, SensorDataReportProtocolService.class);
        add(map, ServiceType.GATEWAY_DEVICE_CONTROL, DeviceControlProtocolService.class);
        add(map, ServiceType.GATEWAY_DEVICE_CONTROL_RESPONSE, DeviceControlResponseProtocolService.class);
        add(map, ServiceType.GATEWAY_DEVICE_CONTROL_BATCH, DeviceControlBatchProtocolService.class);
        add(map, ServiceType.GATEWAY_DEVICE_CONTROL_BATCH_RESPONSE, DeviceControlBatchResponseProtocolService.class);
        add(map, ServiceType.GATEWAY_DEVICE_STATUS_QUERY, DeviceStatusQueryProtocolService.class);
        add(map, ServiceType.GATEWAY_CONFIG_TASK_QUERY, TaskConfigQueryProtocolService.class);
        add(map, ServiceType.GATEWAY_CONFIG_TASK_REPORT, TaskConfigReportProtocolService.class);
        add(map, ServiceType.GATEWAY_CONFIG_TASK, TaskConfigProtocolService.class);
        add(map, ServiceType.GATEWAY_CONFIG_TASK_RESPONSE, TaskConfigResponseProtocolService.class);
        add(map, ServiceType.GATEWAY_CONFIG_TASK_LIST, TaskListProtocolService.class);
        add(map, ServiceType.GATEWAY_CONFIG_TASK_LIST_RESPONSE, TaskListResponseProtocolService.class);
        add(map, ServiceType.GATEWAY_UPGRADE, GatewayUpgradeProtocolService.class);
        add(map, ServiceType.GATEWAY_UPGRADE_STATUS, GatewayUpgradeStatusProtocolService.class);
        add(map, ServiceType.GATEWAY_GNSS, GatewayGnssProtocolService.class);
        add(map, ServiceType.GATEWAY_REBOOT, GatewayRebootProtocolService.class);
        return map;
    }

    private void add(Map<ServiceType, Class<? extends ProtocolService>> map,
                     ServiceType type, Class<? extends ProtocolService> clazz) {
        if (map.put(type, clazz) != null) {
            throw new IllegalStateException("duplicate expected service for " + type);
        }
    }
}
