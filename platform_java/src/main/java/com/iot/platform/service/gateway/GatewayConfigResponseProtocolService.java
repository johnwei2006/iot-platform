package com.iot.platform.service.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.protocol.AbstractUplinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x0A 网关远程配置反馈：回写 0x09 命令结果。 */
@Component
public class GatewayConfigResponseProtocolService extends AbstractUplinkProtocolService {

    private final GatewayUplinkFeedbackService feedbackService;

    public GatewayConfigResponseProtocolService(GatewayUplinkFeedbackService feedbackService) {
        super(ServiceType.GATEWAY_CONFIG_RESPONSE);
        this.feedbackService = feedbackService;
    }

    @Override
    protected ProcessResult doProcess(UplinkMessage message) {
        JsonNode decoded = message == null ? null : message.getServiceDataDecoded();
        feedbackService.markCommandFeedback(message == null ? null : message.getGatewayId(),
                serviceType().getCode(), decoded, message == null ? 0 : message.getEventId());
        return ProcessResult.success(1, 0);
    }
}
