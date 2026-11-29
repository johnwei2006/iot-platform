package com.iot.platform.codec.protocol.encoder.impl;

import com.iot.platform.codec.config.CodecProperties;
import com.iot.platform.codec.protocol.ProtocolRegistry;
import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.codec.protocol.encoder.AbstractSchemaEncoder;
import org.springframework.stereotype.Component;

/** GATEWAY_DEVICE_CONTROL_RESPONSE 协议编码器（字段定义见 protocol-schemas.json）。 */
@Component
public class GatewayDeviceControlResponseEncoder extends AbstractSchemaEncoder {

    public GatewayDeviceControlResponseEncoder(ProtocolRegistry registry, CodecProperties properties) {
        super(ServiceType.GATEWAY_DEVICE_CONTROL_RESPONSE, registry, properties);
    }
}
