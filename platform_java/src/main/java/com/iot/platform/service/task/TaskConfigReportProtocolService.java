package com.iot.platform.service.task;

import com.fasterxml.jackson.databind.JsonNode;
import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.gateway.GatewayUplinkFeedbackService;
import com.iot.platform.service.protocol.AbstractUplinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x22 任务配置上报：回写 0x21 查询命令。 */
@Component
public class TaskConfigReportProtocolService extends AbstractUplinkProtocolService {

    private final GatewayUplinkFeedbackService feedbackService;
    private final TaskConfigUplinkPersistenceService persistenceService;

    public TaskConfigReportProtocolService(GatewayUplinkFeedbackService feedbackService,
                                           TaskConfigUplinkPersistenceService persistenceService) {
        super(ServiceType.GATEWAY_CONFIG_TASK_REPORT);
        this.feedbackService = feedbackService;
        this.persistenceService = persistenceService;
    }

    @Override
    protected ProcessResult doProcess(UplinkMessage message) {
        JsonNode decoded = message == null ? null : message.getServiceDataDecoded();
        ProcessResult result = persistenceService.apply(
                message == null ? null : message.getGatewayId(), decoded);
        feedbackService.markCommandFeedback(message == null ? null : message.getGatewayId(),
                serviceType().getCode(), decoded, message == null ? 0 : message.getEventId());
        return result;
    }
}
