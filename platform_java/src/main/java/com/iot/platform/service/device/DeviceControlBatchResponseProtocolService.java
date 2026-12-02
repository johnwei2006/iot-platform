package com.iot.platform.service.device;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.service.protocol.NoopUplinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x1C 网关设备批量控制反馈：当前无落库要求，保留日志。 */
@Component
public class DeviceControlBatchResponseProtocolService extends NoopUplinkProtocolService {

    public DeviceControlBatchResponseProtocolService() {
        super(ServiceType.GATEWAY_DEVICE_CONTROL_BATCH_RESPONSE);
    }
}
