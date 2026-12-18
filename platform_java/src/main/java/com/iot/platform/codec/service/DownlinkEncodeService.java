package com.iot.platform.codec.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.iot.platform.codec.config.CodecProperties;
import com.iot.platform.codec.exception.CodecRejectException;
import com.iot.platform.codec.model.DeviceProfile;
import com.iot.platform.codec.profile.DeviceProfileCache;
import com.iot.platform.codec.protocol.encoder.TransportEncoderManager;
import com.iot.platform.mq.DownlinkMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Base64;

/**
 * 下行编码：DownlinkMessage.serviceDataDecoded -> 合并 DeviceProfile -> 编码为二进制 base64
 * -> 剥离扩展字段。返回新实例，不修改调用方传入的消息；编码结果直接发布到 proxy.downlink。
 *
 * <p>任何失败都抛出 {@link CodecRejectException}（不受 fail-open 影响），绝不把无效指令发给网关。
 */
@Service
public class DownlinkEncodeService {

    private static final Logger log = LoggerFactory.getLogger(DownlinkEncodeService.class);

    private final DeviceProfileCache profileCache;
    private final TransportEncoderManager encoderManager;
    private final CodecProperties properties;

    @Autowired
    public DownlinkEncodeService(DeviceProfileCache profileCache, TransportEncoderManager encoderManager,
                                 CodecProperties properties) {
        this.profileCache = profileCache;
        this.encoderManager = encoderManager;
        this.properties = properties;
    }

    public DownlinkMessage encode(DownlinkMessage source) {
        if (!properties.isEnabled()) {
            return copyOf(source);
        }
        if (source.getServiceType() <= 0) {
            throw new CodecRejectException("downlink envelope has no numeric serviceType");
        }
        DownlinkMessage out = copyOf(source);
        DeviceProfile profile = profileCache.merge(out.getGatewayId(), profileOf(out));
        out.setServiceVersion(profile.effectiveServiceVersion());
        out.setServiceDataEncoding(profile.effectiveServiceDataEncoding());
        out.setServiceDataProtocolVersion(profile.effectiveServiceDataProtocolVersion());
        out.setServiceEncryption(profile.effectiveServiceEncryption());
        JsonNode decoded = out.getServiceDataDecoded();
        if (decoded != null && !decoded.isNull()) {
            if (!decoded.isObject()) {
                throw new CodecRejectException("serviceDataDecoded must be a JSON object");
            }
            byte[] bytes;
            try {
                bytes = encoderManager.encode(profile, out.getServiceType(), decoded);
            } catch (RuntimeException e) {
                throw new CodecRejectException("encode serviceDataDecoded failed: " + e.getMessage(), e);
            }
            out.setServiceData(Base64.getEncoder().encodeToString(bytes));
            log.info("downlink encode: device={} node={} serviceType={} serviceVersion={} messageId={} "
                            + "eventId={} serviceDataBytes={} encoding={} protocolVersion={} encryption={}",
                    text(out.getGatewayId()), text(out.getNodeId()), out.getServiceType(), out.getServiceVersion(),
                    out.getMessageId(), out.getEventId(), bytes.length, out.getServiceDataEncoding(),
                    out.getServiceDataProtocolVersion(), out.getServiceEncryption());
            if (log.isDebugEnabled()) {
                log.debug("downlink decoded fields: {}", abbreviate(decoded, 2048));
            }
        } else if (isBlank(out.getServiceData())) {
            // 空载荷协议也必须给出字符串：ProxyTcp 的 base64 适配器不接受 JSON null
            out.setServiceData("");
        }
        out.setServiceDataDecoded(null);
        return out;
    }

    /** 0 视为未指定（编码/协议版本/加密 0 不是合法取值），与原 dtm「字段缺失」语义对齐。 */
    private static DeviceProfile profileOf(DownlinkMessage message) {
        DeviceProfile p = new DeviceProfile();
        p.setServiceVersion(zeroAsNull(message.getServiceVersion()));
        p.setServiceDataEncoding(zeroAsNull(message.getServiceDataEncoding()));
        p.setServiceDataProtocolVersion(zeroAsNull(message.getServiceDataProtocolVersion()));
        p.setServiceEncryption(zeroAsNull(message.getServiceEncryption()));
        return p;
    }

    private static Integer zeroAsNull(int value) {
        return value == 0 ? null : value;
    }

    private static DownlinkMessage copyOf(DownlinkMessage source) {
        DownlinkMessage copy = new DownlinkMessage();
        copy.setGatewayId(source.getGatewayId());
        copy.setNodeId(source.getNodeId());
        copy.setServiceType(source.getServiceType());
        copy.setServiceVersion(source.getServiceVersion());
        copy.setServiceData(source.getServiceData());
        copy.setServiceDataEncoding(source.getServiceDataEncoding());
        copy.setServiceDataProtocolVersion(source.getServiceDataProtocolVersion());
        copy.setServiceEncryption(source.getServiceEncryption());
        copy.setMessageId(source.getMessageId());
        copy.setRequestId(source.getRequestId());
        copy.setCommandType(source.getCommandType());
        copy.setGatewayCode(source.getGatewayCode());
        copy.setCreatedBy(source.getCreatedBy());
        copy.setEventId(source.getEventId());
        copy.setEventCreationTime(source.getEventCreationTime());
        copy.setServiceDataDecoded(source.getServiceDataDecoded());
        return copy;
    }

    private static String text(String value) {
        return value == null || value.isEmpty() ? "-" : value;
    }

    private static String abbreviate(JsonNode node, int max) {
        return abbreviate(node == null || node.isNull() ? null : node.toString(), max);
    }

    private static String abbreviate(String value, int max) {
        if (value == null) {
            return "-";
        }
        if (value.length() <= max) {
            return value;
        }
        return value.substring(0, max) + "...(" + value.length() + " chars)";
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
