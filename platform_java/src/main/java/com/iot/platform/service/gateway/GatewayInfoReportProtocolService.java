package com.iot.platform.service.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.model.GatewayInfoHistory;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.repository.gateway.GatewayInfoHistoryRepository;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.protocol.AbstractUplinkProtocolService;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.UUID;

/** 0x06 网关信息上报：快照 + iot_gateway_info 历史，并回写 0x05 查询命令结果。 */
@Component
public class GatewayInfoReportProtocolService extends AbstractUplinkProtocolService {

    private final GatewayInfoHistoryRepository infoHistoryRepository;
    private final GatewayUplinkFeedbackService feedbackService;

    public GatewayInfoReportProtocolService(GatewayInfoHistoryRepository infoHistoryRepository,
                                            GatewayUplinkFeedbackService feedbackService) {
        super(ServiceType.GATEWAY_INFO_REPORT);
        this.infoHistoryRepository = infoHistoryRepository;
        this.feedbackService = feedbackService;
    }

    @Override
    protected ProcessResult doProcess(UplinkMessage message) {
        JsonNode decoded = message == null ? null : message.getServiceDataDecoded();
        long ts = message == null ? 0L : message.getTimestamp();
        Date reportedAt = ts > 0 ? new Date(ts) : new Date();
        String gatewayCode = message == null ? null : message.getGatewayId();
        feedbackService.recordSnapshot(gatewayCode, serviceType().getCode(), "INFO", decoded, reportedAt);

        int processed = 0;
        int skipped = 0;
        if (decoded != null && decoded.isObject()) {
            GatewayInfoHistory history = new GatewayInfoHistory();
            history.setId(UUID.randomUUID().toString());
            history.setGatewayCode(gatewayCode);
            GatewayUplinkFeedbackService.applyInfoFields(decoded, history);
            history.setPayload(decoded.toString());
            history.setReportedAt(reportedAt);
            history.setCreatedAt(new Date());
            infoHistoryRepository.save(history);
            processed = 1;
        } else {
            skipped = 1;
        }
        feedbackService.markCommandFeedback(gatewayCode, serviceType().getCode(), decoded,
                message == null ? 0 : message.getEventId());
        return ProcessResult.success(processed, skipped);
    }
}
