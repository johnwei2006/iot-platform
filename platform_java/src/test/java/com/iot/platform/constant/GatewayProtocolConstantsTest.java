package com.iot.platform.constant;

import com.iot.platform.codec.protocol.ServiceType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 业务侧协议常量必须与协议枚举（protocol-schemas.json）一致，防止两处定义漂移。 */
public class GatewayProtocolConstantsTest {

    @Test
    public void constantsMatchServiceTypeCodes() {
        assertEquals(ServiceType.GATEWAY_INFO_REPORT.getCode(), GatewayProtocolConstants.GATEWAY_INFO_REPORT);
        assertEquals(ServiceType.GATEWAY_CONFIG_REPORT.getCode(), GatewayProtocolConstants.GATEWAY_CONFIG_REPORT);
        assertEquals(ServiceType.GATEWAY_CONFIG.getCode(), GatewayProtocolConstants.GATEWAY_CONFIG);
        assertEquals(ServiceType.GATEWAY_CONFIG_NODE_REPORT.getCode(), GatewayProtocolConstants.GATEWAY_CONFIG_NODE_REPORT);
        assertEquals(ServiceType.GATEWAY_CONFIG_NODE.getCode(), GatewayProtocolConstants.GATEWAY_CONFIG_NODE);
        assertEquals(ServiceType.GATEWAY_CONFIG_NODE_RESPONSE.getCode(), GatewayProtocolConstants.GATEWAY_CONFIG_NODE_RESPONSE);
        assertEquals(ServiceType.GATEWAY_CONFIG_SENSOR_REPORT.getCode(), GatewayProtocolConstants.GATEWAY_CONFIG_SENSOR_REPORT);
        assertEquals(ServiceType.GATEWAY_CONFIG_SENSOR.getCode(), GatewayProtocolConstants.GATEWAY_CONFIG_SENSOR);
        assertEquals(ServiceType.GATEWAY_CONFIG_DEVICE_REPORT.getCode(), GatewayProtocolConstants.GATEWAY_CONFIG_DEVICE_REPORT);
        assertEquals(ServiceType.GATEWAY_CONFIG_DEVICE.getCode(), GatewayProtocolConstants.GATEWAY_CONFIG_DEVICE);
        assertEquals(ServiceType.GATEWAY_CONFIG_TASK_LIST.getCode(), GatewayProtocolConstants.GATEWAY_CONFIG_TASK_LIST);
        assertEquals(ServiceType.GATEWAY_CONFIG_TASK_LIST_RESPONSE.getCode(), GatewayProtocolConstants.GATEWAY_CONFIG_TASK_LIST_RESPONSE);
        assertEquals(ServiceType.GATEWAY_REBOOT.getCode(), GatewayProtocolConstants.GATEWAY_REBOOT);
    }
}
