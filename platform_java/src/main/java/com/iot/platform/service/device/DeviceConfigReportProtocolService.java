package com.iot.platform.service.device;

import com.fasterxml.jackson.databind.JsonNode;
import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.gateway.GatewayUplinkFeedbackService;
import com.iot.platform.service.protocol.AbstractUplinkProtocolService;
import org.springframework.stereotype.Component;

import java.util.Date;

/** 0x14 网关控制设备配置上报：快照 + 回写 0x13 查询命令。 */
@Component
public class DeviceConfigReportProtocolService extends AbstractUplinkProtocolService {

    private final GatewayUplinkFeedbackService feedbackService;
    private final DeviceConfigUplinkPersistenceService persistenceService;

    public DeviceConfigReportProtocolService(GatewayUplinkFeedbackService feedbackService,
                                             DeviceConfigUplinkPersistenceService persistenceService) {
        super(ServiceType.GATEWAY_CONFIG_DEVICE_REPORT);
        this.feedbackService = feedbackService;
        this.persistenceService = persistenceService;
    }

    @Override
    protected ProcessResult doProcess(UplinkMessage message) {
        JsonNode decoded = message == null ? null : message.getServiceDataDecoded();
        long ts = message == null ? 0L : message.getTimestamp();
        Date reportedAt = ts > 0 ? new Date(ts) : new Date();
        String gatewayCode = message == null ? null : message.getGatewayId();
        feedbackService.recordSnapshot(gatewayCode, serviceType().getCode(), "DEVICE", decoded, reportedAt);
        ProcessResult result = persistenceService.apply(gatewayCode, decoded, reportedAt);
        feedbackService.markCommandFeedback(gatewayCode, serviceType().getCode(), decoded,
                message == null ? 0 : message.getEventId());
        return result;
    }
}
