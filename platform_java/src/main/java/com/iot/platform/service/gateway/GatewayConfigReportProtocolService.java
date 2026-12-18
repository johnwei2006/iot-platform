package com.iot.platform.service.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.protocol.AbstractUplinkProtocolService;
import org.springframework.stereotype.Component;

import java.util.Date;

/** 0x08 网关配置上报：确认待下发配置并记录快照。 */
@Component
public class GatewayConfigReportProtocolService extends AbstractUplinkProtocolService {

    private final GatewayConfigService configService;
    private final GatewayUplinkFeedbackService feedbackService;

    public GatewayConfigReportProtocolService(GatewayConfigService configService,
                                              GatewayUplinkFeedbackService feedbackService) {
        super(ServiceType.GATEWAY_CONFIG_REPORT);
        this.configService = configService;
        this.feedbackService = feedbackService;
    }

    @Override
    public ProcessResult process(UplinkMessage message) {
        JsonNode decoded = message == null ? null : message.getServiceDataDecoded();
        long ts = message == null ? 0L : message.getTimestamp();
        Date reportedAt = ts > 0 ? new Date(ts) : new Date();
        String gatewayCode = message == null ? null : message.getGatewayId();
        feedbackService.recordSnapshot(gatewayCode, serviceType().getCode(), "CONFIG", decoded, reportedAt);
        configService.applyUpstream(gatewayCode, decoded, reportedAt);
        feedbackService.markCommandFeedback(gatewayCode, serviceType().getCode(), decoded,
                message == null ? 0 : message.getEventId());
        return ProcessResult.success(1, 0);
    }
}
