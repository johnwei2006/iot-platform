package com.iot.platform.codec.protocol.encoder.impl;

import com.iot.platform.codec.config.CodecProperties;
import com.iot.platform.codec.protocol.ProtocolRegistry;
import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.codec.protocol.encoder.AbstractSchemaEncoder;
import org.springframework.stereotype.Component;

/** GATEWAY_TIME_SYNC_REQUEST 协议编码器（字段定义见 protocol-schemas.json）。 */
@Component
public class GatewayTimeSyncRequestEncoder extends AbstractSchemaEncoder {

    public GatewayTimeSyncRequestEncoder(ProtocolRegistry registry, CodecProperties properties) {
        super(ServiceType.GATEWAY_TIME_SYNC_REQUEST, registry, properties);
    }
}
