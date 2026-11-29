package com.iot.platform.codec.service;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.codec.config.CodecProperties;
import com.iot.platform.codec.exception.CodecRejectException;
import com.iot.platform.codec.model.DeviceProfile;
import com.iot.platform.codec.profile.DeviceProfileCache;
import com.iot.platform.codec.protocol.DecodeResult;
import com.iot.platform.codec.protocol.encoder.TransportEncoderManager;
import com.iot.platform.mq.UplinkMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Base64;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 上行解码：proxy.uplink 原始 JSON -> UplinkMessage -> 合并 DeviceProfile -> 解码 serviceData
 * -> 追加结构化字段。解码结果直接交给进程内处理链，不再经过 MQ 中转。
 *
 * <p>失败语义与原 dtm 一致：fail-open 时把 decodeStatus/decodeError 写入消息继续处理；
 * fail-close 或信封无法解析时抛出 {@link CodecRejectException}，由消费者 nack 进 DLQ。
 */
@Service
public class UplinkDecodeService {

    private static final Logger log = LoggerFactory.getLogger(UplinkDecodeService.class);

    private final DeviceProfileCache profileCache;
    private final TransportEncoderManager encoderManager;
    private final CodecProperties properties;
    private final ObjectMapper mapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private final Set<Integer> warnedUnknown = ConcurrentHashMap.newKeySet();

    @Autowired
    public UplinkDecodeService(DeviceProfileCache profileCache, TransportEncoderManager encoderManager,
                               CodecProperties properties) {
        this.profileCache = profileCache;
        this.encoderManager = encoderManager;
        this.properties = properties;
    }

    public UplinkMessage decode(byte[] body) {
        JsonNode root;
        try {
            root = mapper.readTree(body);
        } catch (Exception e) {
            throw new CodecRejectException("invalid uplink JSON envelope: " + e.getMessage(), e);
        }
        if (root == null || !root.isObject()) {
            throw new CodecRejectException("invalid uplink JSON envelope: not a JSON object");
        }
        UplinkMessage uplink;
        try {
            uplink = mapper.treeToValue(root, UplinkMessage.class);
        } catch (Exception e) {
            throw new CodecRejectException("invalid uplink JSON envelope: " + e.getMessage(), e);
        }
        if (!properties.isEnabled()) {
            return uplink;
        }

        JsonNode typeNode = root.get("serviceType");
        if (typeNode == null || !typeNode.isNumber()) {
            return fail(uplink, "uplink envelope has no numeric serviceType");
        }
        int serviceType = typeNode.intValue();

        DeviceProfile profile = profileCache.merge(uplink.getDeviceId(), profileOf(root));
        byte[] data;
        try {
            data = decodeBase64(uplink.getServiceData());
        } catch (IllegalArgumentException e) {
            return fail(uplink, "invalid base64 serviceData: " + e.getMessage());
        }

        DecodeResult result = encoderManager.decode(profile, serviceType, data);
        uplink.setProtocolName(result.getProtocolName());
        uplink.setTransactionType(result.getTransactionType());
        uplink.setDecodeStatus(result.getStatus().name());
        uplink.setDecodeError(result.getReason());
        if (result.hasDecoded() || result.getStatus() == DecodeResult.Status.EMPTY) {
            uplink.setServiceDataDecoded(result.getDecoded());
        } else {
            uplink.setServiceDataDecoded(null);
        }
        logDecode(uplink, serviceType, data.length, result);
        return uplink;
    }

    /** 设备画像直接取自 JSON 节点：字段缺失保持 null，交给缓存与默认值处理（与原 dtm 一致）。 */
    private DeviceProfile profileOf(JsonNode root) {
        DeviceProfile p = new DeviceProfile();
        p.setServiceVersion(intOrNull(root, "serviceVersion"));
        p.setServiceDataEncoding(intOrNull(root, "serviceDataEncoding"));
        p.setServiceDataProtocolVersion(intOrNull(root, "serviceDataProtocolVersion"));
        p.setServiceEncryption(intOrNull(root, "serviceEncryption"));
        return p;
    }

    private static Integer intOrNull(JsonNode root, String field) {
        JsonNode node = root.get(field);
        return node == null || node.isNull() || !node.isNumber() ? null : node.intValue();
    }

    private UplinkMessage fail(UplinkMessage uplink, String error) {
        log.error("uplink envelope error: {}", error);
        if (!properties.isFailOpen()) {
            throw new CodecRejectException(error);
        }
        uplink.setDecodeStatus(DecodeResult.Status.FAILED.name());
        uplink.setDecodeError(error);
        uplink.setServiceDataDecoded(null);
        return uplink;
    }

    private void logDecode(UplinkMessage message, int serviceType, int length, DecodeResult result) {
        if (result.getStatus() == DecodeResult.Status.OK
                || result.getStatus() == DecodeResult.Status.EMPTY) {
            log.info("uplink decode: device={} serviceType={} protocol={} status={} bytes={}",
                    message.getDeviceId(), serviceType, result.getProtocolName(),
                    result.getStatus(), length);
            if (log.isDebugEnabled()) {
                log.debug("uplink decoded fields: {}", result.getDecoded());
            }
            return;
        }
        if (result.getStatus() == DecodeResult.Status.FAILED) {
            log.warn("uplink decode failed: device={} serviceType={} bytes={} reason={}",
                    message.getDeviceId(), serviceType, length, result.getReason());
        } else if (warnedUnknown.add(serviceType)) {
            log.warn("uplink unsupported: serviceType=0x{} protocol={} reason={} (further messages suppressed)",
                    Integer.toHexString(serviceType), result.getProtocolName(), result.getReason());
        }
    }

    private static byte[] decodeBase64(String base64) {
        if (base64 == null || base64.isEmpty()) {
            return new byte[0];
        }
        return Base64.getDecoder().decode(base64);
    }
}
