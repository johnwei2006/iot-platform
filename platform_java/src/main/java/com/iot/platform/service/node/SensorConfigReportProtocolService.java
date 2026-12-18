package com.iot.platform.service.node;

import com.fasterxml.jackson.databind.JsonNode;
import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.gateway.GatewayUplinkFeedbackService;
import com.iot.platform.service.protocol.AbstractUplinkProtocolService;
import org.springframework.stereotype.Component;

import java.util.Date;

/** 0x10 网关传感器配置上报：快照、命令反馈，并登记 sensorCode/sensorType 元数据。 */
@Component
public class SensorConfigReportProtocolService extends AbstractUplinkProtocolService {

    private final SensorConfigUplinkSupport support;
    private final GatewayUplinkFeedbackService feedbackService;

    public SensorConfigReportProtocolService(SensorConfigUplinkSupport support,
                                             GatewayUplinkFeedbackService feedbackService) {
        super(ServiceType.GATEWAY_CONFIG_SENSOR_REPORT);
        this.support = support;
        this.feedbackService = feedbackService;
    }

    @Override
    public ProcessResult process(UplinkMessage message) {
        JsonNode decoded = message == null ? null : message.getServiceDataDecoded();
        long ts = message == null ? 0L : message.getTimestamp();
        Date reportedAt = ts > 0 ? new Date(ts) : new Date();
        String gatewayCode = message == null ? null : message.getGatewayId();
        feedbackService.recordSnapshot(gatewayCode, serviceType().getCode(), "SENSOR", decoded, reportedAt);
        ProcessResult result = support.apply(gatewayCode,
                message == null ? null : message.getNodeId(), decoded);
        feedbackService.markCommandFeedback(gatewayCode, serviceType().getCode(), decoded,
                message == null ? 0 : message.getEventId());
        return result;
    }
}
