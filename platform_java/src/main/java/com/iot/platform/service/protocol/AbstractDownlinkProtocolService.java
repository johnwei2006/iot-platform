package com.iot.platform.service.protocol;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.mq.DownlinkMessage;
import com.iot.platform.service.DownlinkService;
import com.iot.platform.service.converter.ProcessResult;

/** 下行协议 service 基类：固定协议码，并委托既有 DownlinkService 完成编码与发布。 */
public abstract class AbstractDownlinkProtocolService implements DownlinkProtocolService {

    private final ServiceType serviceType;
    private final DownlinkService downlinkService;

    protected AbstractDownlinkProtocolService(ServiceType serviceType, DownlinkService downlinkService) {
        if (serviceType == null) {
            throw new IllegalArgumentException("serviceType is required");
        }
        if (!serviceType.getDirection().startsWith("downlink")) {
            throw new IllegalArgumentException(serviceType + " is not a downlink protocol");
        }
        if (downlinkService == null) {
            throw new IllegalArgumentException("downlinkService is required");
        }
        this.serviceType = serviceType;
        this.downlinkService = downlinkService;
    }

    @Override
    public final ServiceType serviceType() {
        return serviceType;
    }

    protected final DownlinkService downlinkService() {
        return downlinkService;
    }

    @Override
    public ProcessResult process(DownlinkMessage message) {
        if (message == null) {
            throw new IllegalArgumentException("downlink message is required");
        }
        message.setServiceType(serviceType.getCode());
        downlinkService.send(message);
        return ProcessResult.success(1, 0);
    }
}
