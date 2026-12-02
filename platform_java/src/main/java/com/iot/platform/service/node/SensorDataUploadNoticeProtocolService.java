package com.iot.platform.service.node;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.service.DownlinkService;
import com.iot.platform.service.protocol.AbstractDownlinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x17 通知节点传感器数据上报。 */
@Component
public class SensorDataUploadNoticeProtocolService extends AbstractDownlinkProtocolService {

    public SensorDataUploadNoticeProtocolService(DownlinkService downlinkService) {
        super(ServiceType.GATEWAY_SENSOR_DATA_UPLOAD_NOTICE, downlinkService);
    }
}
