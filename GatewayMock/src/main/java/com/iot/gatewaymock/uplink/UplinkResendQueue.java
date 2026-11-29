package com.iot.gatewaymock.uplink;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.iot.gatewaymock.config.GatewayConfig;

/**
 * 待确认上行队列：按 messageId 等待 SERVICE_ACK，超时按间隔与次数上限重发。
 * 语义对齐固件 transport_message_cache：心跳与 ACK 不入队，ACK 到达即删除，容量有界轮转重发。
 */
public final class UplinkResendQueue {

    private static final int MAX_CAPACITY = 512;

    private final GatewayConfig config;
    private final LinkedHashMap<Integer, PendingUplink> pending = new LinkedHashMap<>();

    public UplinkResendQueue(GatewayConfig config) {
        this.config = config;
    }

    public synchronized void track(int messageId, int serviceType, byte[] payload, long nowMs) {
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
        pending.put(messageId, new PendingUplink(messageId, serviceType, payload, nowMs));
    }

    public synchronized void ack(int messageId) {
        pending.remove(messageId);
    }

    /** 返回本轮需要重发的条目；同时更新其发送时间与次数。 */
    public synchronized List<PendingUplink> due(long nowMs) {
        List<PendingUplink> due = new ArrayList<>();
        for (PendingUplink entry : pending.values()) {
            if (entry.getResendCount() >= config.getMaxResendCount()
                    || nowMs - entry.getFirstSentAtMs() > config.getMaxPendingAgeMs()
                    || nowMs - entry.getLastSentAtMs() < config.getResendIntervalMs()) {
                continue;
            }
            entry.setLastSentAtMs(nowMs);
            entry.incrementResendCount();
            due.add(entry);
        }
        return due;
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

    /** 一条待确认上行（payload 为原始传输层 payload，重发时直接复用）。 */
    public static final class PendingUplink {
        private final int messageId;
        private final int serviceType;
        private final byte[] payload;
        private final long firstSentAtMs;
        private long lastSentAtMs;
        private int resendCount;

        public PendingUplink(int messageId, int serviceType, byte[] payload, long nowMs) {
            this.messageId = messageId;
            this.serviceType = serviceType;
            this.payload = payload;
            this.firstSentAtMs = nowMs;
            this.lastSentAtMs = nowMs;
        }

        public int getMessageId() { return messageId; }
        public int getServiceType() { return serviceType; }
        public byte[] getPayload() { return payload; }
        public long getFirstSentAtMs() { return firstSentAtMs; }
        public long getLastSentAtMs() { return lastSentAtMs; }
        public void setLastSentAtMs(long lastSentAtMs) { this.lastSentAtMs = lastSentAtMs; }
        public int getResendCount() { return resendCount; }
        public void incrementResendCount() { resendCount++; }
    }
}
