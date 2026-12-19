package com.iot.thirdparty.spi;

import java.util.Map;

/** 厂商拉取返回的标准化设备快照（一厂商设备 = 采集节点+控制节点各一）。 */
public class DeviceSnapshot {

    private final String externalDeviceId;
    private final String deviceCategory;
    private final Boolean online;
    private final Map<String, Object> metrics;
    private final Map<String, Object> extraParams;

    public DeviceSnapshot(String externalDeviceId, String deviceCategory, Boolean online,
                          Map<String, Object> metrics, Map<String, Object> extraParams) {
        this.externalDeviceId = externalDeviceId;
        this.deviceCategory = deviceCategory;
        this.online = online;
        this.metrics = metrics;
        this.extraParams = extraParams;
    }

    public String getExternalDeviceId() { return externalDeviceId; }
    public String getDeviceCategory() { return deviceCategory; }
    public Boolean getOnline() { return online; }
    public Map<String, Object> getMetrics() { return metrics; }
    public Map<String, Object> getExtraParams() { return extraParams; }
}
