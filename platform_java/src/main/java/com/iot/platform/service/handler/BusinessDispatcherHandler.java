package com.iot.platform.service.handler;

import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.protocol.UplinkProtocolService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 上行旁路步骤：按 serviceType 唯一映射到一个协议业务 service 并直接返回其结果。
 *
 * <p>每个 serviceType 只允许一个 UplinkProtocolService，重复注册在构造时失败。
 * service 抛异常只记录日志并返回失败结果，不向调用方抛出，保证业务处理故障
 * 不会触发 RabbitMQ 重试或死信。本步骤 critical=false，失败只降级，不影响上行 ACK。
 */
@Component
public class BusinessDispatcherHandler implements UplinkHandler {

    private static final Logger log = LoggerFactory.getLogger(BusinessDispatcherHandler.class);

    private final Map<Integer, UplinkProtocolService> services;

    @Autowired
    public BusinessDispatcherHandler(ObjectProvider<UplinkProtocolService> provider) {
        this(provider == null ? Collections.<UplinkProtocolService>emptyList()
                : provider.orderedStream().collect(Collectors.<UplinkProtocolService>toList()));
    }

    public BusinessDispatcherHandler(List<UplinkProtocolService> services) {
        Map<Integer, UplinkProtocolService> byServiceType =
                new HashMap<Integer, UplinkProtocolService>();
        if (services != null) {
            for (UplinkProtocolService service : services) {
                if (service == null || service.serviceType() == null) {
                    continue;
                }
                int code = service.serviceType().getCode();
                UplinkProtocolService previous = byServiceType.put(code, service);
                if (previous != null) {
                    throw new IllegalStateException("duplicate uplink protocol service for " + code);
                }
            }
        }
        this.services = byServiceType;
    }

    @Override
    public String name() {
        return "businessDispatcher";
    }

    @Override
    public boolean critical() {
        return false;
    }

    @Override
    public void handle(UplinkMessage message) {
        dispatch(message);
    }

    /** 执行业务分派；保留返回值便于单元测试和日志定位。 */
    public ProcessResult dispatch(UplinkMessage message) {
        if (message == null) {
            return ProcessResult.skipped("null uplink message");
        }
        if (!canDispatch(message)) {
            return ProcessResult.skipped("decodeStatus not OK");
        }
        UplinkProtocolService service = services.get(message.getServiceType());
        if (service == null) {
            return ProcessResult.noService();
        }

        long start = System.currentTimeMillis();
        String serviceName = service.getClass().getSimpleName();
        log.info("protocol service start: gatewayId={} serviceType={} service={} messageId={} eventId={} protocol={} nodeId={}",
                message.getGatewayId(), message.getServiceType(), serviceName,
                message.getMessageId(), message.getEventId(), message.getProtocolName(), message.getNodeId());
        ProcessResult result;
        try {
            result = service.process(message);
        } catch (Exception e) {
            log.error("protocol service failed: gatewayId={} serviceType={} service={} reason={}",
                    message.getGatewayId(), message.getServiceType(), serviceName, e.getMessage(), e);
            result = ProcessResult.failure(serviceName + ": " + e.getMessage());
        }
        log.info("uplink protocol dispatch: gatewayId={} serviceType={} service={} result={} costMs={}",
                message.getGatewayId(), message.getServiceType(), serviceName, result,
                System.currentTimeMillis() - start);
        return result;
    }

    private boolean canDispatch(UplinkMessage message) {
        // 老消息可能不带 decodeStatus，此时只要有 serviceType 就允许分派；
        // EMPTY 表示空报文协议解码成功（如 0x01 心跳、0x04 时间同步申请），同样允许分派；
        // 是否需要 serviceDataDecoded 由协议 service 自己判断（空报文协议没有结构化字段）。
        String status = message.getDecodeStatus();
        return status == null || status.isEmpty()
                || "OK".equalsIgnoreCase(status) || "EMPTY".equalsIgnoreCase(status);
    }
}
