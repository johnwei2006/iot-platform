package com.iot.thirdparty.control;

import com.iot.thirdparty.model.ThirdControlMapping;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 等待厂商反馈的控制指令关联表（进程内，重启即失效；平台侧 PENDING/TIMEOUT 仍是权威状态机）。
 *
 * <p>VENDOR_CALLBACK / POLL_STATUS 注册后由回调入口或状态轮询服务完成对账。
 * 厂商报文无 eventId 时，按 vendor + externalDeviceId (+ nodeCode/channel) 回退匹配。</p>
 */
@Component
public class FeedbackCorrelationStore {

    private final Map<Integer, Pending> pending = new ConcurrentHashMap<>();

    public void register(Pending item) {
        if (item != null && item.getEventId() != 0) {
            pending.put(item.getEventId(), item);
        }
    }

    public Pending find(int eventId) {
        return pending.get(eventId);
    }

    public Pending complete(int eventId) {
        return pending.remove(eventId);
    }

    public Pending complete(Pending item) {
        return item == null ? null : complete(item.getEventId());
    }

    /** 回退匹配：显式条件为空时不参与比较，避免厂商回调缺少节点/通道导致漏匹配。 */
    public Pending findByDevice(String vendorCode, String externalDeviceId,
                                String nodeCode, Integer channel) {
        for (Pending item : pending.values()) {
            if (!equals(vendorCode, item.getVendorCode())
                    || !equals(externalDeviceId, item.getExternalDeviceId())) {
                continue;
            }
            if (nodeCode != null && !nodeCode.isEmpty() && !equals(nodeCode, item.getNodeCode())) {
                continue;
            }
            if (channel != null && !channel.equals(item.getChannel())) {
                continue;
            }
            return item;
        }
        return null;
    }

    /** 取出已过期项并移除，避免内存长期增长。 */
    public List<Pending> expired() {
        long now = System.currentTimeMillis();
        List<Pending> result = new ArrayList<>();
        pending.forEach((eventId, item) -> {
            if (item.getExpiresAt() <= now && pending.remove(eventId, item)) {
                result.add(item);
            }
        });
        return result;
    }

    /** 取出到期的 POLL_STATUS 项；lastPollAt 为 0 时立即轮询。 */
    public List<Pending> duePolls(long intervalMs) {
        long now = System.currentTimeMillis();
        List<Pending> result = new ArrayList<>();
        for (Pending item : pending.values()) {
            if (!ThirdControlMapping.MODE_POLL.equals(item.getMode())) {
                continue;
            }
            if (item.getExpiresAt() <= now || now - item.getLastPollAt() >= intervalMs) {
                result.add(item);
            }
        }
        return result;
    }

    public void markPolled(Pending item) {
        if (item != null) {
            item.setLastPollAt(System.currentTimeMillis());
        }
    }

    private static boolean equals(Object a, Object b) {
        return a == null ? b == null : a.equals(b);
    }

    /** 一条待反馈控制指令。 */
    public static class Pending {
        private final int eventId;
        private final String vendorCode;
        private final String gatewayCode;
        private final String deviceCode;
        private final String nodeCode;
        private final String externalDeviceId;
        private final Integer channel;
        private final String action;
        private final Integer value;
        private final String endpointId;
        private final String mode;
        private final String statusMetric;
        private final Integer desiredValue;
        private final long expiresAt;
        private volatile long lastPollAt;

        public Pending(int eventId, String vendorCode, String gatewayCode, String deviceCode,
                       String nodeCode, String externalDeviceId, Integer channel, String action,
                       Integer value, String endpointId, String mode, String statusMetric,
                       Integer desiredValue, long expiresAt) {
            this.eventId = eventId;
            this.vendorCode = vendorCode;
            this.gatewayCode = gatewayCode;
            this.deviceCode = deviceCode;
            this.nodeCode = nodeCode;
            this.externalDeviceId = externalDeviceId;
            this.channel = channel;
            this.action = action;
            this.value = value;
            this.endpointId = endpointId;
            this.mode = mode;
            this.statusMetric = statusMetric;
            this.desiredValue = desiredValue;
            this.expiresAt = expiresAt;
        }

        public int getEventId() { return eventId; }
        public String getVendorCode() { return vendorCode; }
        public String getGatewayCode() { return gatewayCode; }
        public String getDeviceCode() { return deviceCode; }
        public String getNodeCode() { return nodeCode; }
        public String getExternalDeviceId() { return externalDeviceId; }
        public Integer getChannel() { return channel; }
        public String getAction() { return action; }
        public Integer getValue() { return value; }
        public String getEndpointId() { return endpointId; }
        public String getMode() { return mode; }
        public String getStatusMetric() { return statusMetric; }
        public Integer getDesiredValue() { return desiredValue; }
        public long getExpiresAt() { return expiresAt; }
        public long getLastPollAt() { return lastPollAt; }
        public void setLastPollAt(long lastPollAt) { this.lastPollAt = lastPollAt; }
    }
}
