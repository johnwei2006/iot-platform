package com.iot.thirdparty.spi;

import com.iot.thirdparty.model.ThirdEndpoint;
import com.iot.thirdparty.rest.VendorRestClient;

import java.util.List;

/** 厂商 REST 拉取适配器 SPI：新厂商优先配置模板，结构差异大才实现此接口。 */
public interface VendorPullAdapter {

    String vendorCode();

    /** 拉取该厂商全部设备快照（含指标原始值、在线状态）。 */
    List<DeviceSnapshot> pull(ThirdEndpoint endpoint, VendorRestClient client);
}
