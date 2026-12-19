package com.iot.thirdparty.control;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.thirdparty.mapper.ThirdControlMappingMapper;
import com.iot.thirdparty.mapper.ThirdDeviceMappingMapper;
import com.iot.thirdparty.mapper.ThirdEndpointMapper;
import com.iot.thirdparty.model.ThirdControlMapping;
import com.iot.thirdparty.model.ThirdDeviceMapping;
import com.iot.thirdparty.model.ThirdEndpoint;
import com.iot.thirdparty.mq.ThirdDownlinkMessage;
import com.iot.thirdparty.persist.RawLogWriter;
import com.iot.thirdparty.rest.JsyPullAdapter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** 第三方控制总编排：模板优先 → 适配器兜底 → 同步/回调/轮询三类反馈。 */
@Component
public class ControlExecutionService {

    private static final Logger log = LoggerFactory.getLogger(ControlExecutionService.class);

    private final ThirdEndpointMapper endpointMapper;
    private final ThirdDeviceMappingMapper deviceMappingMapper;
    private final ThirdControlMappingMapper controlMappingMapper;
    private final List<ControlAdapter> adapters;
    private final TemplateControlExecutor executor;
    private final FeedbackCorrelationStore feedbackStore;
    private final ControlFeedbackPublisher feedbackPublisher;
    private final RawLogWriter rawLogWriter;

    public ControlExecutionService(ThirdEndpointMapper endpointMapper,
                                   ThirdDeviceMappingMapper deviceMappingMapper,
                                   ThirdControlMappingMapper controlMappingMapper,
                                   List<ControlAdapter> adapters,
                                   TemplateControlExecutor executor,
                                   FeedbackCorrelationStore feedbackStore,
                                   ControlFeedbackPublisher feedbackPublisher,
                                   RawLogWriter rawLogWriter) {
        this.endpointMapper = endpointMapper;
        this.deviceMappingMapper = deviceMappingMapper;
        this.controlMappingMapper = controlMappingMapper;
        this.adapters = adapters;
        this.executor = executor;
        this.feedbackStore = feedbackStore;
        this.feedbackPublisher = feedbackPublisher;
        this.rawLogWriter = rawLogWriter;
    }

    /** 执行一条 third.downlink；失败时尝试立即回 FEEDBACK，并向上抛异常让 MQ nack。 */
    public void execute(ThirdDownlinkMessage message) {
        ThirdEndpoint endpoint = null;
        ThirdDeviceMapping device = null;
        ThirdControlMapping mapping = null;
        try {
            String vendorCode = message.getVendorCode();
            endpoint = endpointMapper.selectOne(Wrappers.<ThirdEndpoint>lambdaQuery()
                    .eq(ThirdEndpoint::getVendorCode, vendorCode)
                    .eq(ThirdEndpoint::getChannelType, ThirdEndpoint.CHANNEL_REST)
                    .eq(ThirdEndpoint::getDirection, "OUT")
                    .eq(ThirdEndpoint::getStatus, ThirdEndpoint.STATUS_ENABLED)
                    .eq(ThirdEndpoint::getIsDeleted, 0)
                    .last("LIMIT 1"));
            if (endpoint == null) {
                throw new IllegalStateException("no enabled REST OUT endpoint: vendor=" + vendorCode);
            }
            device = findDevice(message, endpoint);
            if (device == null) {
                throw new IllegalStateException("third device mapping not found: vendor=" + vendorCode
                        + " externalId=" + message.getExternalDeviceId() + " node=" + message.getNodeCode());
            }
            mapping = findMapping(message, device);
            if (mapping == null) {
                ControlAdapter adapter = adapters.stream()
                        .filter(a -> a.vendorCode().equalsIgnoreCase(vendorCode))
                        .findFirst().orElse(null);
                if (adapter == null) {
                    throw new IllegalStateException("no control adapter for vendor=" + vendorCode);
                }
                mapping = adapter.syntheticMapping(endpoint, message);
            }
            ControlExecutionResult result = executor.execute(endpoint, device, mapping, message);
            FeedbackCorrelationStore.Pending pending = buildPending(message, endpoint, device,
                    mapping, result.getFeedbackMode());
            String mode = result.getFeedbackMode();
            if (ThirdControlMapping.MODE_SYNC.equals(mode)) {
                feedbackPublisher.publish(pending, result.isSuccess(),
                        result.isSuccess() ? "vendor accepted" : "vendor rejected: " + result.getResponse());
            } else if (!result.isSuccess()) {
                feedbackPublisher.publish(pending, false, "vendor rejected: " + result.getResponse());
            } else {
                feedbackStore.register(pending);
                log.info("third control pending feedback: vendor={} eventId={} mode={}",
                        vendorCode, message.getEventId(), mode);
            }
            rawLogWriter.write(vendorCode, message.getGatewayCode(), "OUT", mapping.getHttpPath(),
                    result.getRequestBody() == null ? new byte[0]
                            : result.getRequestBody().getBytes(StandardCharsets.UTF_8),
                    result.isSuccess() ? "OK" : "FAILED", result.getResponse());
            log.info("third control executed: vendor={} eventId={} action={} success={} mode={}",
                    vendorCode, message.getEventId(), message.getAction(), result.isSuccess(), mode);
        } catch (RuntimeException e) {
            feedbackPublisher.publish(buildPending(message, endpoint, device, mapping,
                    ThirdControlMapping.MODE_SYNC), false, e.getMessage());
            log.error("third control execution failed: vendor={} eventId={} reason={}",
                    message.getVendorCode(), message.getEventId(), e.getMessage(), e);
            throw e;
        }
    }

    private ThirdDeviceMapping findDevice(ThirdDownlinkMessage message, ThirdEndpoint endpoint) {
        String vendorCode = endpoint.getVendorCode();
        if (message.getExternalDeviceId() != null && !message.getExternalDeviceId().isEmpty()) {
            return deviceMappingMapper.selectOne(Wrappers.<ThirdDeviceMapping>lambdaQuery()
                    .eq(ThirdDeviceMapping::getVendorCode, vendorCode)
                    .eq(ThirdDeviceMapping::getExternalDeviceId, message.getExternalDeviceId())
                    .eq(ThirdDeviceMapping::getIsDeleted, 0)
                    .last("LIMIT 1"));
        }
        if (message.getNodeCode() != null && !message.getNodeCode().isEmpty()) {
            ThirdDeviceMapping mapping = deviceMappingMapper.selectOne(
                    Wrappers.<ThirdDeviceMapping>lambdaQuery()
                            .eq(ThirdDeviceMapping::getVendorCode, vendorCode)
                            .eq(ThirdDeviceMapping::getControlNodeCode, message.getNodeCode())
                            .eq(ThirdDeviceMapping::getIsDeleted, 0)
                            .last("LIMIT 1"));
            if (mapping != null) {
                return mapping;
            }
            return deviceMappingMapper.selectOne(Wrappers.<ThirdDeviceMapping>lambdaQuery()
                    .eq(ThirdDeviceMapping::getVendorCode, vendorCode)
                    .eq(ThirdDeviceMapping::getCollectNodeCode, message.getNodeCode())
                    .eq(ThirdDeviceMapping::getIsDeleted, 0)
                    .last("LIMIT 1"));
        }
        return null;
    }

    private ThirdControlMapping findMapping(ThirdDownlinkMessage message, ThirdDeviceMapping device) {
        if (device.getDeviceCategory() != null && !device.getDeviceCategory().isBlank()) {
            return controlMappingMapper.selectOne(Wrappers.<ThirdControlMapping>lambdaQuery()
                    .eq(ThirdControlMapping::getVendorCode, message.getVendorCode())
                    .eq(ThirdControlMapping::getDeviceCategory, device.getDeviceCategory())
                    .eq(ThirdControlMapping::getAction, message.getAction())
                    .eq(ThirdControlMapping::getStatus, ThirdControlMapping.STATUS_ENABLED)
                    .eq(ThirdControlMapping::getIsDeleted, 0)
                    .last("LIMIT 1"));
        }
        return controlMappingMapper.selectOne(Wrappers.<ThirdControlMapping>lambdaQuery()
                .eq(ThirdControlMapping::getVendorCode, message.getVendorCode())
                .eq(ThirdControlMapping::getAction, message.getAction())
                .eq(ThirdControlMapping::getStatus, ThirdControlMapping.STATUS_ENABLED)
                .eq(ThirdControlMapping::getIsDeleted, 0)
                .last("LIMIT 1"));
    }

    private FeedbackCorrelationStore.Pending buildPending(ThirdDownlinkMessage message,
                                                          ThirdEndpoint endpoint,
                                                          ThirdDeviceMapping device,
                                                          ThirdControlMapping mapping,
                                                          String mode) {
        String externalId = message.getExternalDeviceId() == null || message.getExternalDeviceId().isEmpty()
                ? device == null ? null : device.getExternalDeviceId() : message.getExternalDeviceId();
        String nodeCode = message.getNodeCode() == null || message.getNodeCode().isEmpty()
                ? device == null ? null : device.getControlNodeCode() : message.getNodeCode();
        String gatewayCode = message.getGatewayCode() == null || message.getGatewayCode().isEmpty()
                ? endpoint == null ? null : endpoint.getGatewayCode() : message.getGatewayCode();
        Map<String, Object> extra = JsyPullAdapter.parseExtra(mapping == null ? null : mapping.getExtraParams());
        String statusMetric = firstText(extra, "statusMetric");
        long timeout = message.getTimeoutSeconds() == null || message.getTimeoutSeconds() <= 0
                ? 120L : message.getTimeoutSeconds();
        return new FeedbackCorrelationStore.Pending(
                message.getEventId(), message.getVendorCode(), gatewayCode, message.getDeviceCode(),
                nodeCode, externalId, message.getChannel(), message.getAction(), message.getValue(),
                endpoint == null ? null : endpoint.getId(), mode == null ? ThirdControlMapping.MODE_SYNC : mode,
                statusMetric, desiredValue(message), System.currentTimeMillis() + timeout * 1000L);
    }

    private static String firstText(Map<String, Object> extra, String key) {
        Object value = extra.get(key);
        return value == null || String.valueOf(value).isEmpty() ? null : String.valueOf(value);
    }

    private static int desiredValue(ThirdDownlinkMessage message) {
        String action = message.getAction();
        if ("ON".equalsIgnoreCase(action) || "OPEN".equalsIgnoreCase(action)) {
            return 1;
        }
        if ("OFF".equalsIgnoreCase(action) || "CLOSE".equalsIgnoreCase(action)
                || "STOP".equalsIgnoreCase(action)) {
            return 0;
        }
        return message.getValue() == null ? 0 : message.getValue();
    }
}
