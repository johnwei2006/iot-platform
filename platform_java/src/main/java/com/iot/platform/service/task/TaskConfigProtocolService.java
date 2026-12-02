package com.iot.platform.service.task;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.service.DownlinkService;
import com.iot.platform.service.protocol.AbstractDownlinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x23 任务配置下发。 */
@Component
public class TaskConfigProtocolService extends AbstractDownlinkProtocolService {

    public TaskConfigProtocolService(DownlinkService downlinkService) {
        super(ServiceType.GATEWAY_CONFIG_TASK, downlinkService);
    }
}
