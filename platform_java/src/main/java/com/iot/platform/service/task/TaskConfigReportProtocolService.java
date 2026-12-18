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

    public TaskConfigReportProtocolService(GatewayUplinkFeedbackService feedbackService) {
        super(ServiceType.GATEWAY_CONFIG_TASK_REPORT);
        this.feedbackService = feedbackService;
    }

    @Override
    public ProcessResult process(UplinkMessage message) {
        JsonNode decoded = message == null ? null : message.getServiceDataDecoded();
        feedbackService.markCommandFeedback(message == null ? null : message.getGatewayId(),
                serviceType().getCode(), decoded, message == null ? 0 : message.getEventId());
        return ProcessResult.success(1, 0);
    }
}
