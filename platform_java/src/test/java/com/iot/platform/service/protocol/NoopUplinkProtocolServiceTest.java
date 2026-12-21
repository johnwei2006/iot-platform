package com.iot.platform.service.protocol;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.device.DeviceControlBatchResponseProtocolService;
import com.iot.platform.service.gateway.GatewayGnssProtocolService;
import com.iot.platform.service.gateway.GatewayHeartBeatProtocolService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class NoopUplinkProtocolServiceTest {

    @Test
    public void unsupportedProtocolIsIgnoredWithoutBusinessData() {
        NoopUplinkProtocolService service = new NoopUplinkProtocolService(ServiceType.GATEWAY_GNSS);
        ProcessResult result = service.process(new UplinkMessage());
        assertEquals(ProcessResult.STATUS_OK, result.getStatus());
        assertEquals(0, result.getProcessed());
        assertEquals(0, result.getSkipped());
    }

    @Test
    public void heartbeatSubclassKeepsServiceType() {
        assertEquals(1, new GatewayHeartBeatProtocolService().serviceType().getCode());
        assertEquals(96, new GatewayGnssProtocolService().serviceType().getCode());
        assertEquals(28, new DeviceControlBatchResponseProtocolService().serviceType().getCode());
    }
}
