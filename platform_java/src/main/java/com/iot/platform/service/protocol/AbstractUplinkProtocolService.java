package com.iot.platform.service.protocol;

import com.iot.platform.codec.protocol.ServiceType;

/** 上行协议 service 基类：固定协议码并校验方向。 */
public abstract class AbstractUplinkProtocolService implements UplinkProtocolService {

    private final ServiceType serviceType;

    protected AbstractUplinkProtocolService(ServiceType serviceType) {
        if (serviceType == null) {
            throw new IllegalArgumentException("serviceType is required");
        }
        if (!serviceType.getDirection().startsWith("uplink")) {
            throw new IllegalArgumentException(serviceType + " is not an uplink protocol");
        }
        this.serviceType = serviceType;
    }

    @Override
    public final ServiceType serviceType() {
        return serviceType;
    }
}
