package com.iot.platform.service.device;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.model.ControlLog;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.repository.ControlLogRepository;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.control.ControlExecutionService;
import com.iot.platform.service.control.ControlLogStateMachine;
import com.iot.platform.service.protocol.AbstractUplinkProtocolService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;

/** 0x1A 网关设备控制反馈：按 deviceId + nodeId + channel 迁移控制记录状态。 */
@Component
public class DeviceControlResponseProtocolService extends AbstractUplinkProtocolService {

    private static final Logger log = LoggerFactory.getLogger(DeviceControlResponseProtocolService.class);

    private final ControlLogRepository controlLogRepository;
    private final ControlLogStateMachine stateMachine;

    public DeviceControlResponseProtocolService(ControlLogRepository controlLogRepository,
                                                ControlLogStateMachine stateMachine) {
        super(ServiceType.GATEWAY_DEVICE_CONTROL_RESPONSE);
        this.controlLogRepository = controlLogRepository;
        this.stateMachine = stateMachine;
    }

    @Override
    public ProcessResult process(UplinkMessage message) {
        JsonNode decoded = message.getServiceDataDecoded();
        if (decoded == null || !decoded.isObject()) {
            return ProcessResult.success(0, 1);
        }
        String nodeId = decoded.path("nodeId").asText(null);
        JsonNode devices = decoded.path("devices");
        if (nodeId == null || !devices.isArray()) {
            log.debug("device control feedback without nodeId/devices: deviceId={}", message.getDeviceId());
            return ProcessResult.success(0, 1);
        }
        int processed = 0;
        int skipped = 0;
        for (JsonNode device : devices) {
            int channel = device.path("channel").asInt(-1);
            int channelResult = device.path("channelResult").asInt(0);
            List<ControlLog> pending = controlLogRepository.findAll(Wrappers.<ControlLog>lambdaQuery()
                    .eq(ControlLog::getDeviceId, message.getDeviceId())
                    .eq(ControlLog::getNodeId, nodeId)
                    .eq(ControlLog::getChannel, channel)
                    .eq(ControlLog::getResult, ControlExecutionService.RESULT_PENDING));
            for (ControlLog clog : pending) {
                stateMachine.applyFeedback(clog, channelResult);
                processed++;
            }
            if (pending.isEmpty()) {
                skipped++;
            }
        }
        return ProcessResult.success(processed, skipped);
    }
}
