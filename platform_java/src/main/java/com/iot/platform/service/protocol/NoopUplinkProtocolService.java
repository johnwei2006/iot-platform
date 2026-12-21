package com.iot.platform.service.protocol;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.service.converter.ProcessResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 空报文/暂未实现业务协议的默认上行 service：只记录日志，不伪造业务数据。 */
public class NoopUplinkProtocolService extends AbstractUplinkProtocolService {

    private static final Logger log = LoggerFactory.getLogger(NoopUplinkProtocolService.class);

    public NoopUplinkProtocolService(ServiceType serviceType) {
        super(serviceType);
    }

    @Override
    protected ProcessResult doProcess(UplinkMessage message) {
        if (serviceType().isUnsupported()) {
            log.warn("unsupported uplink protocol ignored: serviceType={} deviceId={}",
                    serviceType().getCode(), message == null ? null : message.getGatewayId());
        } else {
            log.debug("uplink protocol has no business action: serviceType={} deviceId={}",
                    serviceType().getCode(), message == null ? null : message.getGatewayId());
        }
        return ProcessResult.success(0, 0);
    }
}
