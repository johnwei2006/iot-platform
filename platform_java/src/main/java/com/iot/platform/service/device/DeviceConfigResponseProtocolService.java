package com.iot.platform.service.device;

import com.fasterxml.jackson.databind.JsonNode;
import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.gateway.GatewayUplinkFeedbackService;
import com.iot.platform.service.protocol.AbstractUplinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x16 网关控制设备配置反馈：回写 0x15 配置命令。 */
@Component
public class DeviceConfigResponseProtocolService extends AbstractUplinkProtocolService {

    private final GatewayUplinkFeedbackService feedbackService;

    public DeviceConfigResponseProtocolService(GatewayUplinkFeedbackService feedbackService) {
        super(ServiceType.GATEWAY_CONFIG_DEVICE_RESPONSE);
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
