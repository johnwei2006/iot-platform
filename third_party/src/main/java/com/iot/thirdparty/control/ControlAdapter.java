package com.iot.thirdparty.control;

import com.iot.thirdparty.model.ThirdControlMapping;
import com.iot.thirdparty.model.ThirdEndpoint;
import com.iot.thirdparty.mq.ThirdDownlinkMessage;

/**
 * 厂商控制适配器兜底：仅在 control_mapping 未配置时提供默认模板。
 * 模板优先，适配器不直接发 HTTP，避免两套执行语义。
 */
public interface ControlAdapter {

    String vendorCode();

    /** 返回该厂商的默认控制模板；无可用配置时抛异常，由调用方标记失败。 */
    ThirdControlMapping syntheticMapping(ThirdEndpoint endpoint, ThirdDownlinkMessage message);
}
