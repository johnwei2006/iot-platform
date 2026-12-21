package com.iot.platform.service.device;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.model.ControlLog;
import com.iot.platform.model.DeviceCtrl;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.repository.ControlLogRepository;
import com.iot.platform.repository.device.DeviceCtrlRepository;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.control.ControlExecutionService;
import com.iot.platform.service.gateway.GatewayUplinkFeedbackService;
import com.iot.platform.service.control.ControlLogStateMachine;
import com.iot.platform.service.protocol.AbstractUplinkProtocolService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.List;

/** 0x1A 网关设备控制反馈：优先按 eventId 迁移控制记录状态，旧报文回退 deviceId + nodeId + channel。 */
@Component
public class DeviceControlResponseProtocolService extends AbstractUplinkProtocolService {

    private static final Logger log = LoggerFactory.getLogger(DeviceControlResponseProtocolService.class);

    private final ControlLogRepository controlLogRepository;
    private final DeviceCtrlRepository deviceRepository;
    private final ControlLogStateMachine stateMachine;
    private final GatewayUplinkFeedbackService feedbackService;

    public DeviceControlResponseProtocolService(ControlLogRepository controlLogRepository,
                                                DeviceCtrlRepository deviceRepository,
                                                ControlLogStateMachine stateMachine,
                                                GatewayUplinkFeedbackService feedbackService) {
        super(ServiceType.GATEWAY_DEVICE_CONTROL_RESPONSE);
        this.controlLogRepository = controlLogRepository;
        this.deviceRepository = deviceRepository;
        this.stateMachine = stateMachine;
        this.feedbackService = feedbackService;
    }

    @Override
    protected ProcessResult doProcess(UplinkMessage message) {
        JsonNode decoded = message.getServiceDataDecoded();
        if (decoded == null || !decoded.isObject()) {
            return ProcessResult.success(0, 1);
        }
        String nodeId = decoded.path("nodeId").asText(null);
        JsonNode devices = decoded.path("devices");
        if (nodeId == null || !devices.isArray()) {
            log.debug("device control feedback without nodeId/devices: deviceId={}", message.getGatewayId());
            return ProcessResult.success(0, 1);
        }
        int eventId = message.getEventId();
        int processed = 0;
        int skipped = 0;
        for (JsonNode device : devices) {
            int channel = device.path("channel").asInt(-1);
            // channelResult 1=成功；字段缺失时按成功处理（兼容旧固件不带该字段的报文）
            int channelResult = device.path("channelResult").asInt(ControlExecutionService.FEEDBACK_OK);
            Integer status = device.hasNonNull("status") ? device.path("status").asInt() : null;
            Integer value = device.hasNonNull("value") ? device.path("value").asInt() : null;
            ControlLog target = null;
            if (eventId > 0) {
                target = controlLogRepository.findByEventId(eventId);
                if (target == null || !ControlExecutionService.RESULT_PENDING.equals(target.getResult())) {
                    log.debug("device control feedback ignored by eventId: eventId={} channel={} status={}",
                            eventId, channel, target == null ? null : target.getResult());
                    skipped++;
                    continue;
                }
            } else {
                List<ControlLog> pending = controlLogRepository.findAll(Wrappers.<ControlLog>lambdaQuery()
                        .eq(ControlLog::getDeviceId, message.getGatewayId())
                        .eq(ControlLog::getNodeId, nodeId)
                        .eq(ControlLog::getChannel, channel)
                        .eq(ControlLog::getResult, ControlExecutionService.RESULT_PENDING)
                        .last("LIMIT 1"));
                target = pending.isEmpty() ? null : pending.get(0);
            }
            if (target == null) {
                skipped++;
                continue;
            }
            if (stateMachine.applyFeedback(target, channelResult, status, value)) {
                if (channelResult == ControlExecutionService.FEEDBACK_OK) {
                    syncDeviceStatus(nodeId, channel, status, value);
                }
                processed++;
            } else {
                skipped++;
            }
        }
        markGatewayCommandFeedback(message, decoded);
        return ProcessResult.success(processed, skipped);
    }

    /** 控制成功后同步设备当前状态；控制日志仍是权威执行记录。 */
    private void syncDeviceStatus(String nodeId, int channel, Integer status, Integer value) {
        if (deviceRepository == null || (status == null && value == null)) {
            return;
        }
        String state = status != null ? String.valueOf(status)
                : (value != null ? String.valueOf(value) : null);
        if (state == null) {
            return;
        }
        for (DeviceCtrl device : deviceRepository.findByNodeCode(nodeId)) {
            if (channel == parseInt(device.getChannel())) {
                device.setStatus(state);
                device.setUpdateBy("protocol:0x1A");
                device.setUpdateTime(new Date());
                deviceRepository.save(device);
                return;
            }
        }
    }

    private static int parseInt(String text) {
        if (text == null || text.trim().isEmpty()) {
            return -1;
        }
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** 0x1A 同时关闭通用网关命令日志；业务关联只按 eventId，不按 channel 或 messageId。 */
    private void markGatewayCommandFeedback(UplinkMessage message, JsonNode decoded) {
        if (feedbackService == null || message == null) {
            return;
        }
        // controlResponse/channelResult 1=成功；字段缺失时按成功处理（兼容旧固件报文）
        int controlResponse = decoded.path("controlResponse").asInt(ControlExecutionService.FEEDBACK_OK);
        boolean channelFailed = false;
        JsonNode devices = decoded.path("devices");
        if (devices.isArray()) {
            for (JsonNode device : devices) {
                if (device.path("channelResult").asInt(ControlExecutionService.FEEDBACK_OK) != ControlExecutionService.FEEDBACK_OK) {
                    channelFailed = true;
                    break;
                }
            }
        }
        boolean ok = controlResponse == ControlExecutionService.FEEDBACK_OK && !channelFailed;
        ObjectNode feedback = JsonNodeFactory.instance.objectNode();
        feedback.put("result", ok ? "SUCCESS" : "FAIL");
        feedback.put("message", ok ? "device control success" : "device control failed");
        feedbackService.markCommandFeedback(message.getGatewayId(), serviceType().getCode(),
                feedback, message.getEventId());
    }
}
