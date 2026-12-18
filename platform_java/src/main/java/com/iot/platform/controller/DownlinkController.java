package com.iot.platform.controller;

import com.iot.platform.common.ApiResponse;
import com.iot.platform.mq.DownlinkMessage;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.protocol.DownlinkProtocolService;
import com.iot.platform.service.protocol.ProtocolDownlinkServiceRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/devices")
public class DownlinkController {

    @Autowired
    private ProtocolDownlinkServiceRegistry protocolServiceRegistry;

    @PostMapping("/{id}/downlink")
    public ApiResponse<?> downlink(@PathVariable String id, @RequestBody DownlinkMessage dm) {
        dm.setGatewayId(id);
        DownlinkProtocolService service = protocolServiceRegistry.find(dm.getServiceType());
        if (service == null) {
            return ApiResponse.fail(400, "unsupported serviceType: " + dm.getServiceType());
        }
        ProcessResult result = service.process(dm);
        return ApiResponse.success(result);
    }
}
