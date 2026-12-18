package com.iot.platform.service.node;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.mq.DownlinkMessage;
import com.iot.platform.service.DownlinkService;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.protocol.AbstractDownlinkProtocolService;
import org.springframework.stereotype.Component;

/**
 * 0x11 网关节点传感器配置下发。
 *
 * <p>发送前登记 sensorCode/sensorType，保持旧 SensorConfigConverter 对该协议的元数据行为。
 */
@Component
public class SensorConfigProtocolService extends AbstractDownlinkProtocolService {

    private final SensorConfigUplinkSupport support;

    public SensorConfigProtocolService(DownlinkService downlinkService, SensorConfigUplinkSupport support) {
        super(ServiceType.GATEWAY_CONFIG_SENSOR, downlinkService);
        this.support = support;
    }

    @Override
    public ProcessResult process(DownlinkMessage message) {
        if (message != null && message.getServiceDataDecoded() != null) {
            support.apply(message.getGatewayId(), message.getNodeId(), message.getServiceDataDecoded());
        }
        return super.process(message);
    }
}
