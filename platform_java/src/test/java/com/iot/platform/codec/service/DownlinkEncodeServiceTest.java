package com.iot.platform.codec.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.iot.platform.codec.config.CodecProperties;
import com.iot.platform.codec.config.WorkerProperties;
import com.iot.platform.codec.exception.CodecRejectException;
import com.iot.platform.codec.profile.DeviceProfileCache;
import com.iot.platform.codec.protocol.ProtocolRegistry;
import com.iot.platform.codec.protocol.ProtocolTestSupport;
import com.iot.platform.codec.protocol.encoder.TransportEncoderManager;
import com.iot.platform.mq.DownlinkMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/** 进程内下行编码：结构化字段编码、剥离扩展字段、空载荷、不修改入参、失败拒绝。 */
public class DownlinkEncodeServiceTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private CodecProperties properties;
    private DownlinkEncodeService service;

    @BeforeEach
    public void setUp() throws Exception {
        ProtocolRegistry registry = new ProtocolRegistry();
        registry.init();
        properties = new CodecProperties();
        TransportEncoderManager manager = ProtocolTestSupport.manager(registry, properties);
        service = new DownlinkEncodeService(new DeviceProfileCache(new WorkerProperties()), manager, properties);
    }

    @Test
    public void encodesStructuredPayloadAndStripsDecodedField() {
        DownlinkMessage dm = message(99);
        ObjectNode decoded = mapper.createObjectNode();
        decoded.put("appType", 1);
        decoded.put("action", 2);
        dm.setServiceDataDecoded(decoded);

        DownlinkMessage out = service.encode(dm);

        assertNotNull(out.getServiceData());
        assertNull(out.getServiceDataDecoded());
        assertNotNull(dm.getServiceDataDecoded(), "source message must not be mutated");
    }

    @Test
    public void resolvedProfileDefaultsAreWrittenBackToOutboundMessage() {
        DownlinkMessage dm = new DownlinkMessage();
        dm.setGatewayId("D2");
        dm.setServiceType(99);
        ObjectNode decoded = mapper.createObjectNode();
        decoded.put("appType", 1);
        decoded.put("action", 1);
        dm.setServiceDataDecoded(decoded);

        DownlinkMessage out = service.encode(dm);

        assertEquals(1, out.getServiceVersion());
        assertEquals(2, out.getServiceDataEncoding());
        assertEquals(1, out.getServiceDataProtocolVersion());
        assertEquals(0, out.getServiceEncryption());
        assertEquals(0, dm.getServiceVersion(), "source message must not be mutated");
        assertEquals(0, dm.getServiceDataEncoding(), "source message must not be mutated");
    }

    @Test
    public void legacyBase64PayloadIsKept() {
        DownlinkMessage dm = message(99);
        dm.setServiceData("AQI=");

        assertEquals("AQI=", service.encode(dm).getServiceData());
    }

    @Test
    public void emptyPayloadBecomesEmptyString() {
        assertEquals("", service.encode(message(99)).getServiceData());
    }

    @Test
    public void missingServiceTypeIsRejected() {
        DownlinkMessage dm = message(0);
        try {
            service.encode(dm);
            fail("expected CodecRejectException");
        } catch (CodecRejectException expected) {
            assertTrue(expected.getMessage().contains("serviceType"));
        }
    }

    @Test
    public void nonObjectDecodedPayloadIsRejected() {
        DownlinkMessage dm = message(99);
        dm.setServiceDataDecoded(mapper.createObjectNode().numberNode(1));
        try {
            service.encode(dm);
            fail("expected CodecRejectException");
        } catch (CodecRejectException expected) {
            assertTrue(expected.getMessage().contains("JSON object"));
        }
    }

    @Test
    public void disabledCodecPassesThroughUntouched() {
        properties.setEnabled(false);
        DownlinkMessage dm = message(99);
        ObjectNode decoded = mapper.createObjectNode();
        decoded.put("action", 2);
        dm.setServiceDataDecoded(decoded);

        assertEquals(decoded, service.encode(dm).getServiceDataDecoded());
    }

    private DownlinkMessage message(int serviceType) {
        DownlinkMessage dm = new DownlinkMessage();
        dm.setGatewayId("D1");
        dm.setServiceType(serviceType);
        dm.setServiceVersion(1);
        dm.setServiceDataEncoding(2);
        dm.setServiceDataProtocolVersion(1);
        return dm;
    }
}
