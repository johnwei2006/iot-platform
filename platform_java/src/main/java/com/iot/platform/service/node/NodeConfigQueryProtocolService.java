package com.iot.platform.service.node;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.service.DownlinkService;
import com.iot.platform.service.protocol.AbstractDownlinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x0B 网关节点配置信息查询：空报文下发。 */
@Component
public class NodeConfigQueryProtocolService extends AbstractDownlinkProtocolService {

    public NodeConfigQueryProtocolService(DownlinkService downlinkService) {
        super(ServiceType.GATEWAY_CONFIG_NODE_QUERY, downlinkService);
    }
}
