package com.iot.platform.service.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.protocol.AbstractUplinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x5C 网关 OTA 状态上报：按 eventId 回写 0x5B 升级指令结果。 */
@Component
public class GatewayUpgradeStatusProtocolService extends AbstractUplinkProtocolService {

    private final GatewayUplinkFeedbackService feedbackService;

    public GatewayUpgradeStatusProtocolService(GatewayUplinkFeedbackService feedbackService) {
        super(ServiceType.GATEWAY_UPGRADE_STATUS);
        this.feedbackService = feedbackService;
    }

    @Override
    public ProcessResult process(UplinkMessage message) {
        JsonNode decoded = message == null ? null : message.getServiceDataDecoded();
        int status = decoded == null ? 0 : decoded.path("status").asInt();
        int percent = decoded == null ? 0 : decoded.path("percent").asInt();
        boolean failed = status == 3 || status == 6;
        ObjectNode feedback = JsonNodeFactory.instance.objectNode();
        feedback.put("result", failed ? "FAIL" : "SUCCESS");
        feedback.put("message", "gateway upgrade status=" + status + ", percent=" + percent);
        if (decoded != null) {
            feedback.put("upgradeId", decoded.path("id").asText());
            feedback.put("appType", decoded.path("appType").asInt());
            feedback.put("status", status);
            feedback.put("percent", percent);
            feedback.put("nodeId", decoded.path("nodeId").asText());
        }
        feedbackService.markCommandFeedback(message == null ? null : message.getGatewayId(),
                serviceType().getCode(), feedback, message == null ? 0 : message.getEventId());
        return ProcessResult.success(1, 0);
    }
}
