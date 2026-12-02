package com.iot.platform.service.task;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.service.DownlinkService;
import com.iot.platform.service.protocol.AbstractDownlinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x21 任务配置查询。 */
@Component
public class TaskConfigQueryProtocolService extends AbstractDownlinkProtocolService {

    public TaskConfigQueryProtocolService(DownlinkService downlinkService) {
        super(ServiceType.GATEWAY_CONFIG_TASK_QUERY, downlinkService);
    }
}
