package com.iot.platform.service.protocol;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.service.converter.ProcessResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 上行协议 service 基类：固定协议码并校验方向，统一为各协议 process 加执行日志。 */
public abstract class AbstractUplinkProtocolService implements UplinkProtocolService {

    private final Logger log = LoggerFactory.getLogger(getClass());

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

    /**
     * 模板方法：统一记录每个协议 service 的进入、结果与异常，业务实现在 {@link #doProcess}。
     * 异常保持向上抛出，由 BusinessDispatcherHandler 捕获降级，不改变原有 ACK 语义。
     */
    @Override
    public final ProcessResult process(UplinkMessage message) {
        long start = System.currentTimeMillis();
        log.info("protocol process start: service={} serviceType={} gatewayId={} nodeId={} messageId={} eventId={}",
                getClass().getSimpleName(), serviceType.getCode(),
                message == null ? null : message.getGatewayId(),
                message == null ? null : message.getNodeId(),
                message == null ? 0 : message.getMessageId(),
                message == null ? 0 : message.getEventId());
        ProcessResult result;
        try {
            result = doProcess(message);
        } catch (Exception e) {
            log.error("protocol process failed: service={} serviceType={} gatewayId={} reason={}",
                    getClass().getSimpleName(), serviceType.getCode(),
                    message == null ? null : message.getGatewayId(), e.getMessage(), e);
            throw e;
        }
        log.info("protocol process done: service={} serviceType={} gatewayId={} result={} costMs={}",
                getClass().getSimpleName(), serviceType.getCode(),
                message == null ? null : message.getGatewayId(), result,
                System.currentTimeMillis() - start);
        return result;
    }

    /** 协议业务实现，由基类 {@link #process} 统一包裹日志后调用。 */
    protected abstract ProcessResult doProcess(UplinkMessage message);
}
