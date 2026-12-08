package com.iot.gatewaymock.uplink;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntSupplier;

import com.iot.gatewaymock.codec.GatewayFrameCodec;
import com.iot.gatewaymock.config.GatewayConfig;

/**
 * 待确认上行队列：按 messageId 等待 SERVICE_ACK，超时按间隔与次数上限重发。
 * 语义对齐固件 transport_message_cache：心跳与 ACK 不入队，ACK 到达即删除，容量有界轮转重发。
 * 重发同一业务保持 eventId 不变、生成新 messageId，并按新 messageId 重新入队等待 ACK。
 * 由于 ACK 可能对应重发前的旧 messageId，队列记住每条业务发送过的全部 messageId，
 * 命中任意一个即清除该待确认业务，避免旧 ACK 晚到后继续重复上报。
 */
public final class UplinkResendQueue {

    private static final int MAX_CAPACITY = 512;

    private final GatewayConfig config;
    private final LinkedHashMap<Integer, PendingUplink> pending = new LinkedHashMap<>();

    public UplinkResendQueue(GatewayConfig config) {
        this.config = config;
    }

    public synchronized void track(int messageId, int serviceType, byte[] payload, long nowMs) {
        track(messageId, 0, serviceType, payload, nowMs);
    }

    /** 记录待确认上行及其业务 eventId；serviceData 已包含在 payload 中。 */
    public synchronized void track(int messageId, int eventId, int serviceType,
                                   byte[] payload, long nowMs) {
        if (messageId == 0 || serviceType == 0 || serviceType == 1) {
            return;
        }
        if (pending.containsKey(messageId)) {
            return;
        }
        if (pending.size() >= MAX_CAPACITY) {
            Integer oldest = pending.keySet().iterator().next();
            pending.remove(oldest);
        }
        pending.put(messageId, new PendingUplink(messageId, eventId, serviceType, payload, nowMs));
    }

    public synchronized void ack(int messageId) {
        // 重发会换 messageId；旧 ACK 晚到时也必须按同一个业务(eventId)清掉 pending
        var iterator = pending.values().iterator();
        while (iterator.hasNext()) {
            PendingUplink entry = iterator.next();
            if (entry.wasSentAs(messageId)) {
                iterator.remove();
            }
        }
    }

    /** 返回本轮需要重发的条目；兼容旧调用方，不改变 messageId。 */
    public synchronized List<PendingUplink> due(long nowMs) {
        return due(nowMs, null);
    }

    /**
     * 返回本轮需要重发的条目；给定时，每条按新 messageId 重新编码并按新 ID 入队。
     * eventId、serviceData、firstSentAt 与 resendCount 跟随条目保留。
     */
    public synchronized List<PendingUplink> due(long nowMs, IntSupplier messageIdSupplier) {
        List<PendingUplink> due = new ArrayList<>();
        Map<Integer, PendingUplink> rekeyed = new LinkedHashMap<>();
        Set<Integer> assigned = new HashSet<>();
        for (PendingUplink entry : pending.values()) {
            if (entry.getResendCount() >= config.getMaxResendCount()
                    || nowMs - entry.getFirstSentAtMs() > config.getMaxPendingAgeMs()
                    || nowMs - entry.getLastSentAtMs() < config.getResendIntervalMs()) {
                continue;
            }
            entry.setLastSentAtMs(nowMs);
            entry.incrementResendCount();
            if (messageIdSupplier != null) {
                int newMessageId = messageIdSupplier.getAsInt();
                if (newMessageId != entry.getMessageId() && !pending.containsKey(newMessageId)
                        && assigned.add(newMessageId)) {
                    rekeyed.put(entry.getMessageId(), entry);
                    entry.rekey(newMessageId, withMessageId(entry.getPayload(), newMessageId));
                }
            }
            due.add(entry);
        }
        for (Map.Entry<Integer, PendingUplink> change : rekeyed.entrySet()) {
            pending.remove(change.getKey());
            pending.put(change.getValue().getMessageId(), change.getValue());
        }
        return due;
    }

    /** 只改 payload 中定长段的 messageId（小端）并重算 XOR CRC，其余字节原样保留。 */
    private static byte[] withMessageId(byte[] payload, int messageId) {
        int offset = GatewayFrameCodec.TRANSPORT_HEAD_SIZE + 28;
        if (payload == null || payload.length <= offset + 4) {
            return payload;
        }
        byte[] copy = payload.clone();
        copy[offset] = (byte) (messageId & 0xFF);
        copy[offset + 1] = (byte) ((messageId >>> 8) & 0xFF);
        copy[offset + 2] = (byte) ((messageId >>> 16) & 0xFF);
        copy[offset + 3] = (byte) ((messageId >>> 24) & 0xFF);
        copy[copy.length - 1] = GatewayFrameCodec.xorChecksum(copy, 0, copy.length - 1);
        return copy;
    }

    /** 清理超过次数上限或年龄上限的条目，返回清理数量。 */
    public synchronized int expire(long nowMs) {
        int removed = 0;
        var iterator = pending.values().iterator();
        while (iterator.hasNext()) {
            PendingUplink entry = iterator.next();
            if (entry.getResendCount() >= config.getMaxResendCount()
                    || nowMs - entry.getFirstSentAtMs() > config.getMaxPendingAgeMs()) {
                iterator.remove();
                removed++;
            }
        }
        return removed;
    }

    public synchronized int size() {
        return pending.size();
    }

    public synchronized void clear() {
        pending.clear();
    }

    /** 一条待确认上行（payload 始终为当前待确认的传输层 payload，重发时换新 messageId）。 */
    public static final class PendingUplink {
        private final int eventId;
        private final int serviceType;
        private final long firstSentAtMs;
        private final Set<Integer> sentMessageIds = new HashSet<>();
        private int messageId;
        private byte[] payload;
        private long lastSentAtMs;
        private int resendCount;

        public PendingUplink(int messageId, int serviceType, byte[] payload, long nowMs) {
            this(messageId, 0, serviceType, payload, nowMs);
        }

        public PendingUplink(int messageId, int eventId, int serviceType,
                             byte[] payload, long nowMs) {
            this.messageId = messageId;
            this.sentMessageIds.add(messageId);
            this.eventId = eventId;
            this.serviceType = serviceType;
            this.payload = payload;
            this.firstSentAtMs = nowMs;
            this.lastSentAtMs = nowMs;
        }

        public int getMessageId() { return messageId; }
        public int getEventId() { return eventId; }
        public int getServiceType() { return serviceType; }
        public byte[] getPayload() { return payload; }
        public long getFirstSentAtMs() { return firstSentAtMs; }
        public long getLastSentAtMs() { return lastSentAtMs; }
        public void setLastSentAtMs(long lastSentAtMs) { this.lastSentAtMs = lastSentAtMs; }
        public int getResendCount() { return resendCount; }
        public void incrementResendCount() { resendCount++; }

        boolean wasSentAs(int messageId) {
            return sentMessageIds.contains(messageId);
        }

        void rekey(int messageId, byte[] payload) {
            // 旧 ID 用于兜住迟到的 ACK，新 ID 是当前等待确认的 ID，两者都要可命中
            sentMessageIds.add(this.messageId);
            sentMessageIds.add(messageId);
            this.messageId = messageId;
            this.payload = payload;
        }
    }
}
