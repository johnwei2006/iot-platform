package com.iot.platform.codec.service;

import com.iot.platform.codec.config.CodecProperties;
import com.iot.platform.codec.config.WorkerProperties;
import com.iot.platform.codec.exception.CodecRejectException;
import com.iot.platform.codec.profile.DeviceProfileCache;
import com.iot.platform.codec.protocol.ProtocolRegistry;
import com.iot.platform.codec.protocol.ProtocolTestSupport;
import com.iot.platform.codec.protocol.encoder.TransportEncoderManager;
import com.iot.platform.mq.UplinkMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/** 进程内上行解码：结构化字段、未知协议、设备画像合并、fail-open / fail-close。 */
public class UplinkDecodeServiceTest {

    private CodecProperties properties;
    private DeviceProfileCache profileCache;
    private UplinkDecodeService service;

    @BeforeEach
    public void setUp() throws Exception {
        ProtocolRegistry registry = new ProtocolRegistry();
        registry.init();
        properties = new CodecProperties();
        TransportEncoderManager manager = ProtocolTestSupport.manager(registry, properties);
        profileCache = new DeviceProfileCache(new WorkerProperties());
        service = new UplinkDecodeService(profileCache, manager, properties);
    }

    @Test
    public void decodesStructuredUplink() {
        UplinkMessage up = service.decode(uplinkJson(101, "AQI=", 2));

        assertEquals("GATEWAY_REBOOT", up.getProtocolName());
        assertEquals("OK", up.getDecodeStatus());
        assertEquals("downlink", up.getTransactionType());
        assertEquals(1, up.getServiceDataDecoded().path("appType").asInt());
        assertEquals(2, up.getServiceDataDecoded().path("action").asInt());
        assertEquals("AQI=", up.getServiceData());
        assertNotNull(profileCache.get("D1"), "profile should be cached");
    }

    @Test
    public void unknownServiceTypePassesThroughWithUnsupportedStatus() {
        UplinkMessage up = service.decode(uplinkJson(2, "MTIzNDU2Nzg5MA==", 2));

        assertEquals("UNSUPPORTED", up.getDecodeStatus());
        assertNull(up.getServiceDataDecoded());
        assertEquals("MTIzNDU2Nzg5MA==", up.getServiceData());
    }

    @Test
    public void missingServiceTypeFailOpenMarksFailedAndContinues() {
        properties.setFailOpen(true);

        UplinkMessage up = service.decode("{\"deviceId\":\"D1\",\"serviceData\":\"AQI=\"}"
                .getBytes(StandardCharsets.UTF_8));

        assertEquals("FAILED", up.getDecodeStatus());
        assertTrue(up.getDecodeError().contains("serviceType"));
        assertEquals("D1", up.getDeviceId());
    }

    @Test
    public void missingServiceTypeFailCloseRejects() {
        properties.setFailOpen(false);
        try {
            service.decode("{\"deviceId\":\"D1\"}".getBytes(StandardCharsets.UTF_8));
            fail("expected CodecRejectException");
        } catch (CodecRejectException expected) {
            assertTrue(expected.getMessage().contains("serviceType"));
        }
    }

    @Test
    public void invalidJsonAlwaysRejectsRegardlessOfFailOpen() {
        properties.setFailOpen(true);
        try {
            service.decode("not-json".getBytes(StandardCharsets.UTF_8));
            fail("expected CodecRejectException");
        } catch (CodecRejectException expected) {
            assertTrue(expected.getMessage().contains("invalid uplink JSON"));
        }
    }

    @Test
    public void disabledCodecPassesEnvelopeThroughWithoutDecoding() {
        properties.setEnabled(false);

        UplinkMessage up = service.decode(uplinkJson(101, "AQI=", 2));

        assertEquals(101, up.getServiceType());
        assertNull(up.getDecodeStatus());
        assertNull(up.getServiceDataDecoded());
    }

    private byte[] uplinkJson(int serviceType, String serviceData, int encoding) {
        return ("{\"deviceId\":\"D1\",\"nodeId\":\"\",\"eventId\":1,\"serviceType\":" + serviceType
                + ",\"serviceVersion\":1,\"serviceDataEncoding\":" + encoding
                + ",\"serviceDataProtocolVersion\":1,\"serviceEncryption\":0,"
                + "\"serviceData\":\"" + serviceData + "\"}").getBytes(StandardCharsets.UTF_8);
    }
}
