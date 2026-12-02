package com.iot.platform.service.protocol;

import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.service.converter.ProcessResult;

/**
 * 上行协议 service：由 BusinessDispatcherHandler 按 serviceType 唯一映射调用。
 */
public interface UplinkProtocolService extends ProtocolService {

    ProcessResult process(UplinkMessage message);
}
