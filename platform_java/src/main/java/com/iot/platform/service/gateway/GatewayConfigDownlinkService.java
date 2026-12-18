package com.iot.platform.service.gateway;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.constant.GatewayProtocolConstants;
import com.iot.platform.mq.DownlinkMessage;
import com.iot.platform.model.GatewayCommandLog;
import com.iot.platform.repository.gateway.GatewayCommandLogRepository;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.protocol.DownlinkProtocolService;
import com.iot.platform.service.protocol.ProtocolDownlinkServiceRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 网关命令下发统一入口：幂等、命令日志、配置快照与协议注册表派发。 */
@Service
public class GatewayConfigDownlinkService {

    private static final Logger log = LoggerFactory.getLogger(GatewayConfigDownlinkService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final GatewayCommandLogRepository commandLogRepository;
    private final ProtocolDownlinkServiceRegistry protocolRegistry;
    private final GatewayConfigService configService;
    private final ObjectMapper mapper = new ObjectMapper();

    public GatewayConfigDownlinkService(GatewayCommandLogRepository commandLogRepository,
                                        ProtocolDownlinkServiceRegistry protocolRegistry,
                                        GatewayConfigService configService) {
        this.commandLogRepository = commandLogRepository;
        this.protocolRegistry = protocolRegistry;
        this.configService = configService;
    }

    /** 下发配置命令；requestId 相同视为幂等，直接返回已有记录。 */
    public GatewayCommandLog send(String gatewayCode, String deviceId, int serviceType,
                                  String commandType, Map<String, Object> decoded,
                                  String requestId, String createdBy) {
        if (gatewayCode == null || gatewayCode.isEmpty()) {
            throw new IllegalArgumentException("gatewayCode 不能为空");
        }
        ServiceType type = ServiceType.of(serviceType);
        if (decoded == null || (decoded.isEmpty() && (type == null || !type.isEmpty()))) {
            throw new IllegalArgumentException("serviceDataDecoded 不能为空");
        }
        DownlinkProtocolService protocol = protocolRegistry.find(serviceType);
        if (protocol == null) {
            throw new IllegalArgumentException("unsupported serviceType: " + serviceType);
        }
        // 幂等判定必须在配置快照变更前完成，避免重复请求覆盖配置。
        if (requestId != null && !requestId.isEmpty()) {
            GatewayCommandLog existing = commandLogRepository.findByRequestId(requestId);
            if (existing != null) {
                return existing;
            }
        }
        boolean radioConfig = serviceType == GatewayProtocolConstants.GATEWAY_CONFIG;
        if (radioConfig) {
            configService.savePending(gatewayCode, decoded);
        }
        String json;
        try {
            json = mapper.writeValueAsString(decoded);
        } catch (Exception e) {
            throw new IllegalArgumentException("serviceDataDecoded 不是合法 JSON", e);
        }
        GatewayCommandLog record = new GatewayCommandLog();
        record.setId(UUID.randomUUID().toString());
        record.setGatewayCode(gatewayCode);
        record.setServiceType(serviceType);
        record.setCommandType(commandType);
        record.setRequestId(requestId);
        record.setEventId(nextEventId());
        record.setPayload(json);
        record.setStatus(GatewayCommandLog.PENDING);
        record.setCreatedBy(createdBy);
        record.setCreatedAt(new Date());
        commandLogRepository.save(record);

        DownlinkMessage message = new DownlinkMessage();
        message.setGatewayId(deviceId != null && !deviceId.isEmpty() ? deviceId : gatewayCode);
        message.setServiceType(serviceType);
        message.setServiceDataDecoded(mapper.valueToTree(decoded));
        message.setEventId(record.getEventId());
        message.setRequestId(requestId);
        message.setCommandType(commandType);
        message.setGatewayCode(gatewayCode);
        message.setCreatedBy(createdBy);
        try {
            ProcessResult result = protocol.process(message);
            if (result != null && ProcessResult.STATUS_ERROR.equals(result.getStatus())) {
                throw new IllegalStateException(result.getError() == null
                        ? "downlink protocol failed" : result.getError());
            }
            record.setSentAt(new Date());
            if (type != null && "downlink".equals(type.getDirection())) {
                record.setStatus(GatewayCommandLog.SUCCESS);
                record.setResult("SUCCESS");
                record.setReason("downlink sent without business response");
                record.setFinishedAt(new Date());
            }
            commandLogRepository.save(record);
            if (radioConfig) {
                configService.markSent(gatewayCode);
            }
            log.info("gateway command downlink sent: gateway={} serviceType={} command={} requestId={} eventId={}",
                    gatewayCode, serviceType, commandType, requestId, record.getEventId());
            return record;
        } catch (RuntimeException e) {
            record.setStatus(GatewayCommandLog.FAILED);
            record.setReason(reasonOf(e));
            record.setFinishedAt(new Date());
            commandLogRepository.save(record);
            if (radioConfig) {
                configService.markFailed(gatewayCode);
            }
            log.error("gateway command downlink failed: gateway={} serviceType={} command={} requestId={} eventId={}",
                    gatewayCode, serviceType, commandType, requestId, record.getEventId(), e);
            throw e;
        }
    }

    private int nextEventId() {
        for (int i = 0; i < 10; i++) {
            int candidate = RANDOM.nextInt(Integer.MAX_VALUE - 1) + 1;
            if (commandLogRepository.findByEventId(candidate) == null) {
                return candidate;
            }
        }
        throw new IllegalStateException("无法生成唯一 eventId");
    }

    private static String reasonOf(Throwable e) {
        String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        return reason.length() > 255 ? reason.substring(0, 255) : reason;
    }

    public List<GatewayCommandLog> logs(String gatewayCode, Integer serviceType, int limit) {
        var q = Wrappers.<GatewayCommandLog>lambdaQuery();
        if (gatewayCode != null && !gatewayCode.isEmpty()) q.eq(GatewayCommandLog::getGatewayCode, gatewayCode);
        if (serviceType != null) q.eq(GatewayCommandLog::getServiceType, serviceType);
        q.orderByDesc(GatewayCommandLog::getCreatedAt).last("LIMIT " + Math.max(1, Math.min(limit, 500)));
        return commandLogRepository.findAll(q);
    }

    /** 网关重启固定参数：appType=1（应用），action=1（重启）。 */
    public GatewayCommandLog reboot(String gatewayCode, String deviceId, int appType, String requestId, String createdBy) {
        return send(gatewayCode, deviceId, GatewayProtocolConstants.GATEWAY_REBOOT, "REBOOT",
                Map.of("appType", appType, "action", 1), requestId, createdBy);
    }
}
