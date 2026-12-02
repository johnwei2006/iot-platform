package com.iot.platform.service.protocol;

import com.iot.platform.mq.DownlinkMessage;
import com.iot.platform.service.converter.ProcessResult;

/** 下行协议 service：由 controller 按 serviceType 选择，内部复用通用下行发送管线。 */
public interface DownlinkProtocolService extends ProtocolService {

    ProcessResult process(DownlinkMessage message);
}
