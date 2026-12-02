package com.iot.platform.service.task;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.service.DownlinkService;
import com.iot.platform.service.protocol.AbstractDownlinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x25 任务列表配置下发。 */
@Component
public class TaskListProtocolService extends AbstractDownlinkProtocolService {

    public TaskListProtocolService(DownlinkService downlinkService) {
        super(ServiceType.GATEWAY_CONFIG_TASK_LIST, downlinkService);
    }
}
