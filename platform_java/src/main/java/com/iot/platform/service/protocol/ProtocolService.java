package com.iot.platform.service.protocol;

import com.iot.platform.codec.protocol.ServiceType;

/** 协议级业务 service 的公共标记：每个实现只服务一个 ServiceType。 */
public interface ProtocolService {

    ServiceType serviceType();
}
