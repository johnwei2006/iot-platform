package com.iot.gatewaymock.net;

import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.iot.gatewaymock.codec.DecodeResult;
import com.iot.gatewaymock.codec.GatewayFrameCodec;
import com.iot.gatewaymock.codec.ProtocolCodec;
import com.iot.gatewaymock.config.GatewayConfig;
import com.iot.gatewaymock.model.TransportMessage;

/** 网关侧下行处理：解码业务字段、对业务下行回 ACK、识别 NAK 与重复报文。 */
public final class DownlinkReceiver implements Consumer<TransportMessage> {

    private static final Logger log = LoggerFactory.getLogger(DownlinkReceiver.class);
    private static final int MAX_SEEN_EVENTS = 4096;

    private final GatewayConfig config;
    private final GatewayConnection connection;
    private final ProtocolCodec codec;
    private final Supplier<byte[]> tokenSupplier;
    /** 幂等按业务事件去重：eventId<=0 时才退回传输标识 messageId。 */
    private final Set<Integer> seenEventIds = new LinkedHashSet<>();
    private int processedBusinessCount;

    private volatile AckListener ackListener = NOOP_LISTENER;

    public DownlinkReceiver(GatewayConfig config, GatewayConnection connection,
                            ProtocolCodec codec, Supplier<byte[]> tokenSupplier) {
        this.config = config;
        this.connection = connection;
        this.codec = codec;
        this.tokenSupplier = tokenSupplier;
    }

    public void setAckListener(AckListener listener) {
        this.ackListener = listener == null ? NOOP_LISTENER : listener;
    }

    @Override
    public void accept(TransportMessage message) {
        int serviceType = message.getServiceType();
        if (serviceType == ProtocolCodec.SERVICE_ACK) {
            handleAck(message);
            return;
        }
        if (serviceType == GatewayAuthenticator.AUTH_RESPONSE
                || serviceType == GatewayAuthenticator.AUTH_REQUEST) {
            return;
        }

        int eventId = message.getEventId();
        int dedupeKey = eventId > 0 ? eventId : message.getMessageId();
        boolean duplicate = !seenEventIds.add(dedupeKey);
        if (seenEventIds.size() > MAX_SEEN_EVENTS) {
            int oldest = seenEventIds.iterator().next();
            seenEventIds.remove(oldest);
        }
        DecodeResult business = message.getBusiness();
        if (!duplicate) {
            processedBusinessCount++;
            log.info("downlink eventId={} messageId={} type={} (0x{}) {} status={} encoding={} bytes={}{}",
                    eventId, message.getMessageId(), serviceType,
                    String.format("%02X", serviceType), codec.name(serviceType),
                    business == null ? "-" : business.getStatus(),
                    message.getServiceDataEncoding(), message.getServiceData().length,
                    business == null || business.getBusiness() == null ? ""
                            : " fields=" + compact(business.getBusiness().toString()));
        } else {
            log.debug("duplicate downlink eventId={} messageId={} type={} (0x{})",
                    eventId, message.getMessageId(), serviceType,
                    String.format("%02X", serviceType));
        }

        try {
            byte[] ack = GatewayFrameCodec.buildPayload(config.getDeviceId(),
                    ProtocolCodec.SERVICE_ACK, new byte[0],
                    eventId, message.getMessageId(), tokenSupplier.get());
            connection.send(ack);
        } catch (IOException e) {
            log.warn("failed to send SERVICE_ACK for eventId={} messageId={}: {}",
                    eventId, message.getMessageId(), e.getMessage());
        }
    }

    /** 已处理的业务下行次数（重复 eventId 不计数），供单测观察幂等效果。 */
    int getProcessedBusinessCount() {
        return processedBusinessCount;
    }

    private void handleAck(TransportMessage message) {
        byte[] data = message.getServiceData();
        if (data.length == 0) {
            log.debug("uplink ACK messageId={}", message.getMessageId());
            ackListener.onAck(message.getMessageId());
            return;
        }
        int code = data[0] & 0xFF;
        log.warn("uplink NAK messageId={} code={} ({})", message.getMessageId(), code,
                code == 1 || code == 2 ? "token invalid / not authenticated" : "unknown");
        ackListener.onNak(code);
        if (code == 1 || code == 2) {
            ackListener.onAuthRequired();
        }
    }

    private static String compact(String text) {
        return text.length() <= 240 ? text : text.substring(0, 240) + "...";
    }

    /** ACK/NAK 回调，由重发队列与状态机注入。 */
    public interface AckListener {
        void onAck(int messageId);
        void onNak(int code);
        void onAuthRequired();
    }

    private static final AckListener NOOP_LISTENER = new AckListener() {
        @Override public void onAck(int messageId) { }
        @Override public void onNak(int code) { }
        @Override public void onAuthRequired() { }
    };
}
