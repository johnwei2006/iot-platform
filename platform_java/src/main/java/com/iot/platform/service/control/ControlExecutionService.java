package com.iot.platform.service.control;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.platform.codec.protocol.ServiceType;

import com.iot.platform.mq.DownlinkMessage;
import com.iot.platform.mapper.ThirdDeviceMappingMapper;
import com.iot.platform.model.Gateway;
import com.iot.platform.model.Node;
import com.iot.platform.model.ThirdDeviceMapping;
import com.iot.platform.repository.ControlLogRepository;
import com.iot.platform.repository.gateway.GatewayRepository;
import com.iot.platform.repository.node.NodeRepository;
import com.iot.platform.service.DownlinkService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.iot.platform.model.ControlLog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.Date;
import java.util.List;
import java.util.UUID;

/**
 * 控制下发执行 + ControlLog 状态机：
 * <ul>
 *   <li>下发：组装 0x19 网关设备控制指令走 {@link DownlinkService} 真实链路（platform_java 进程内编码 → ProxyTcp → 网关）；</li>
 *   <li>PENDING：指令已投递 MQ，等待设备 0x1A 回报；</li>
 *   <li>TIMEOUT：由 {@link ControlLogStateMachine} 定时扫描判定（超时未回报）；</li>
 *   <li>FAILED：下发同步失败（MQ 不可用等）直接落败；</li>
 *   <li>SUCCESS / FAILED（回报）：由 DeviceControlResponseProtocolService 按 0x1A 更新。</li>
 * </ul>
 */
@Service
public class ControlExecutionService {

    private static final Logger log = LoggerFactory.getLogger(ControlExecutionService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    public static final String RESULT_PENDING = "PENDING";
    public static final String RESULT_SUCCESS = "SUCCESS";
    public static final String RESULT_TIMEOUT = "TIMEOUT";
    public static final String RESULT_FAILED = "FAILED";
    public static final String RESULT_PARTIAL = "PARTIAL";

    public static final String SOURCE_MANUAL = "MANUAL";
    public static final String SOURCE_RULE = "RULE";
    public static final String SOURCE_GROUP = "GROUP";

    /**
     * 0x19 devices[].action 操作码（协议假设约定）：
     * 1=开关（value 1 开 / 0 关），2=停止，3=开度（value 0-100%）。
     */
    public static final int OP_SWITCH = 1;
    public static final int OP_STOP = 2;
    public static final int OP_LEVEL = 3;

    /** 0x1A controlResponse / channelResult：1 视为成功（与固件 bool 约定一致），其余视为失败。 */
    public static final int FEEDBACK_OK = 1;

    private final DownlinkService downlinkService;
    private final ControlLogRepository controlLogRepository;
    private final NodeRepository nodeRepository;
    private final ObjectMapper objectMapper;
    private final GatewayRepository gatewayRepository;
    private final ThirdDeviceMappingMapper thirdDeviceMappingMapper;

    /** 兼容既有单测/调用方；Spring 使用下方完整构造函数。 */
    public ControlExecutionService(DownlinkService downlinkService,
                                   ControlLogRepository controlLogRepository,
                                   NodeRepository nodeRepository,
                                   ObjectMapper objectMapper) {
        this(downlinkService, controlLogRepository, nodeRepository, objectMapper, null, null);
    }

    @Autowired
    public ControlExecutionService(DownlinkService downlinkService,
                                   ControlLogRepository controlLogRepository,
                                   @Autowired(required = false) NodeRepository nodeRepository,
                                   ObjectMapper objectMapper,
                                   @Autowired(required = false) GatewayRepository gatewayRepository,
                                   @Autowired(required = false) ThirdDeviceMappingMapper thirdDeviceMappingMapper) {
        this.downlinkService = downlinkService;
        this.controlLogRepository = controlLogRepository;
        this.nodeRepository = nodeRepository;
        this.objectMapper = objectMapper;
        this.gatewayRepository = gatewayRepository;
        this.thirdDeviceMappingMapper = thirdDeviceMappingMapper;
    }

    @Value("${app.control.timeout-seconds:120}")
    public void setTimeoutSeconds(long timeoutSeconds) {
        this.timeoutSeconds = timeoutSeconds;
    }

    private long timeoutSeconds = 120;

    public long getTimeoutSeconds() {
        return timeoutSeconds;
    }

    /**
     * 对单台受控设备下发动作并落 PENDING 控制记录。
     *
     * @param action ON / OFF / OPEN / CLOSE / STOP / LEVEL 及 iA100G 扩展动作（MODE_* / PID_* / SET_* / DEBUG_* / ALARM_* / EXIT / TIMER_RESET）
     */
    public ControlLog executeDevice(GatewayEntry entry, String action, String actionValue,
                                    String ruleId, String ruleName, String source,
                                    String plotId, String orgCode) {
        ControlLog clog = new ControlLog();
        clog.setId(UUID.randomUUID().toString());
        clog.setRuleId(ruleId);
        clog.setRuleName(ruleName);
        clog.setDeviceId(entry.getDeviceId());
        clog.setNodeId(entry.getNodeId());
        clog.setChannel(entry.getChannel());
        clog.setDeviceName(entry.getDeviceName());
        clog.setSource(source);
        clog.setPlotId(plotId);
        clog.setAction(action);
        clog.setActionValue(actionValue);
        clog.setOrgCode(orgCode);
        clog.setCreatedAt(new Date());
        try {
            DownlinkMessage message = buildControlMessage(entry, action, actionValue);
            message.setCreatedBy(source);
            clog.setEventId(message.getEventId());
            downlinkService.send(message);
            clog.setResult(RESULT_PENDING);
            clog.setDetail("指令已发送，等待设备回报");
        } catch (RuntimeException e) {
            log.warn("control downlink failed: device={} action={} err={}", entry.getDeviceId(), action, e.getMessage());
            clog.setResult(RESULT_FAILED);
            clog.setDetail("指令未下发：" + e.getMessage());
            clog.setFinishedAt(new Date());
        }
        return controlLogRepository.save(clog);
    }

    /** 组装 0x19 网关设备控制 DownlinkMessage（serviceType=25，结构化 serviceDataDecoded）。 */
    public DownlinkMessage buildControlMessage(GatewayEntry entry, String action, String actionValue) {
        int op;
        int value;
        switch (action) {
            case "ON":
            case "OPEN":
            case "MODE_AUTO":
            case "PID_AUTO":
            case "DEBUG_OXYGEN_ON":
            case "DEBUG_COOLER_ON":
            case "DEBUG_POWER_ON":
            case "ALARM_SILENCE":
            case "ALARM_CLEAR":
            case "TIMER_RESET":
                op = OP_SWITCH;
                value = 1;
                break;
            case "OFF":
            case "CLOSE":
            case "MODE_DEBUG":
            case "PID_MANUAL":
            case "DEBUG_OXYGEN_OFF":
            case "DEBUG_COOLER_OFF":
            case "DEBUG_POWER_OFF":
                op = OP_SWITCH;
                value = 0;
                break;
            case "STOP":
            case "EXIT":
                op = OP_STOP;
                value = 0;
                break;
            case "LEVEL":
            case "MODE_CYCLE":
            case "MODE_TIMER":
                op = OP_LEVEL;
                value = parsePercent(actionValue);
                break;
            case "SET_OZONE":
            case "SET_CURRENT":
            case "SET_COOL_TEMP":
                op = OP_LEVEL;
                value = parseRawInt(actionValue);
                break;
            default:
                throw new IllegalArgumentException("unsupported control action: " + action);
        }
        ObjectNode decoded = objectMapper.createObjectNode();
        decoded.put("nodeId", entry.getNodeId());
        decoded.put("deviceSize", 1);
        ArrayNode devices = decoded.putArray("devices");
        ObjectNode d = devices.addObject();
        d.put("channel", entry.getChannel() == null ? 0 : entry.getChannel());
        d.put("action", op);
        d.put("value", value);

        String gatewayCode = resolveGatewayCode(entry);
        DownlinkMessage message = new DownlinkMessage();
        message.setGatewayId(gatewayCode);
        message.setGatewayCode(gatewayCode);
        message.setNodeId(entry.getNodeId());
        message.setServiceType(ServiceType.GATEWAY_DEVICE_CONTROL.getCode());
        message.setServiceVersion(1);
        message.setServiceDataEncoding(2);
        message.setServiceDataProtocolVersion(1);
        message.setServiceEncryption(0);
        message.setServiceDataDecoded(decoded);
        message.setEventId(nextEventId());
        applyThirdPartyTarget(message, gatewayCode, entry, normalizeAction(action), value);
        return message;
    }

    /** 虚拟网关控制：按 gateway_kind 填充 third.downlink 契约字段，保留内置 0x19 报文不变。 */
    private void applyThirdPartyTarget(DownlinkMessage message, String gatewayCode,
                                       GatewayEntry entry, String action, int value) {
        Gateway gateway = findGateway(gatewayCode);
        if (gateway == null || gateway.getGatewayKind() == null
                || !gateway.getGatewayKind().startsWith("THIRD_")) {
            return;
        }
        message.setTargetKind(gateway.getGatewayKind());
        message.setVendorCode(gateway.getVendorCode());
        message.setDeviceCode(entry.getDeviceId());
        message.setExternalDeviceId(resolveExternalDeviceId(gateway.getVendorCode(), entry.getNodeId()));
        message.setChannel(entry.getChannel());
        message.setAction(action);
        message.setValue(value);
        message.setTimeoutSeconds((int) Math.min(timeoutSeconds, Integer.MAX_VALUE));
    }

    private Gateway findGateway(String gatewayCode) {
        if (gatewayRepository == null || gatewayCode == null || gatewayCode.isBlank()) {
            return null;
        }
        try {
            return gatewayRepository.findByDeviceId(gatewayCode).orElse(null);
        } catch (RuntimeException e) {
            log.warn("lookup gateway kind failed: gateway={} err={}", gatewayCode, e.getMessage());
            return null;
        }
    }

    private String resolveExternalDeviceId(String vendorCode, String nodeCode) {
        if (thirdDeviceMappingMapper == null || vendorCode == null || nodeCode == null) {
            return null;
        }
        try {
            ThirdDeviceMapping mapping = thirdDeviceMappingMapper.selectOne(
                    Wrappers.<ThirdDeviceMapping>lambdaQuery()
                            .eq(ThirdDeviceMapping::getVendorCode, vendorCode)
                            .eq(ThirdDeviceMapping::getControlNodeCode, nodeCode)
                            .eq(ThirdDeviceMapping::getIsDeleted, 0)
                            .last("LIMIT 1"));
            if (mapping == null) {
                mapping = thirdDeviceMappingMapper.selectOne(
                        Wrappers.<ThirdDeviceMapping>lambdaQuery()
                                .eq(ThirdDeviceMapping::getVendorCode, vendorCode)
                                .eq(ThirdDeviceMapping::getCollectNodeCode, nodeCode)
                                .eq(ThirdDeviceMapping::getIsDeleted, 0)
                                .last("LIMIT 1"));
            }
            return mapping == null ? null : mapping.getExternalDeviceId();
        } catch (RuntimeException e) {
            log.warn("resolve third external device failed: vendor={} node={} err={}",
                    vendorCode, nodeCode, e.getMessage());
            return null;
        }
    }

    private static String normalizeAction(String action) {
        if ("OPEN".equals(action)) {
            return "ON";
        }
        if ("CLOSE".equals(action)) {
            return "OFF";
        }
        return action;
    }

    /**
     * 下行报文的 deviceId 必须是网关编码：ProxyTcp 按 deviceId 查 TCP 终端注册表
     * （注册键为网关编码），且报文传输头的网关 ID 也取自该字段。
     * 前端/规则里的 entry.deviceId 可能是控制设备编码，这里按节点归属网关归一化；
     * 查不到时回退 entry.deviceId（网关级目标保持不变）。
     */
    private String resolveGatewayCode(GatewayEntry entry) {
        if (nodeRepository != null && entry.getNodeId() != null && !entry.getNodeId().isBlank()) {
            try {
                Node node = nodeRepository.findByNodeCode(entry.getNodeId()).orElse(null);
                if (node != null && node.getGatewayCode() != null && !node.getGatewayCode().isBlank()) {
                    return node.getGatewayCode();
                }
            } catch (RuntimeException e) {
                log.warn("resolve gateway code failed: node={} err={}", entry.getNodeId(), e.getMessage());
            }
        }
        return entry.getDeviceId();
    }

    private int nextEventId() {
        for (int i = 0; i < 10; i++) {
            int candidate = RANDOM.nextInt(Integer.MAX_VALUE - 1) + 1;
            if (controlLogRepository.findByEventId(candidate) == null) {
                return candidate;
            }
        }
        throw new IllegalStateException("无法生成唯一 eventId");
    }

    /** 解析设备列表 JSON；格式非法时返回空列表（不允许下发）。 */
    public List<GatewayEntry> parseDevices(String devicesJson) {
        if (devicesJson == null || devicesJson.isEmpty()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(devicesJson,
                    objectMapper.getTypeFactory().constructCollectionType(List.class, GatewayEntry.class));
        } catch (Exception e) {
            log.warn("invalid control rule devices json: {}", e.getMessage());
            return List.of();
        }
    }

    private static int parsePercent(String actionValue) {
        if (actionValue == null || actionValue.isEmpty()) {
            return 0;
        }
        try {
            int v = (int) Double.parseDouble(actionValue);
            return Math.max(0, Math.min(100, v));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** 第三方设定值原样透传（不按 0-100 开度裁剪），用于浓度/电流/温度等设定。 */
    private static int parseRawInt(String actionValue) {
        if (actionValue == null || actionValue.isEmpty()) {
            return 0;
        }
        try {
            return (int) Math.round(Double.parseDouble(actionValue));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
