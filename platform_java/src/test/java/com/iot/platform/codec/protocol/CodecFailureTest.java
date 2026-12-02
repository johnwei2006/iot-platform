package com.iot.platform.codec.protocol;

import com.iot.platform.codec.config.CodecProperties;
import com.iot.platform.codec.model.DeviceProfile;
import com.iot.platform.codec.protocol.encoder.TransportEncoderManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 容错：未知类型、空载荷、截断、加密、版本、超长计数都必须 fail-open 而不是抛 MQ 异常。 */
public class CodecFailureTest {

    private ProtocolRegistry registry;
    private TransportEncoderManager manager;
    private DeviceProfile binaryProfile;

    @BeforeEach
    public void setUp() throws Exception {
        registry = new ProtocolRegistry();
        registry.init();
        manager = ProtocolTestSupport.manager(registry);
        binaryProfile = ProtocolTestSupport.profile(2, 1, 0);
    }

    @Test
    public void unknownServiceTypeIsUnsupported() {
        DecodeResult r = manager.decode(binaryProfile, 2, "1234567890".getBytes());
        assertEquals(DecodeResult.Status.UNSUPPORTED, r.getStatus());
        assertTrue(r.getReason().contains("unknown serviceType"));
    }

    @Test
    public void gnssWithoutSchemaIsUnsupported() {
        DecodeResult r = manager.decode(binaryProfile, 0x60, new byte[]{1, 2, 3});
        assertEquals(DecodeResult.Status.UNSUPPORTED, r.getStatus());
        assertEquals(r.getStatus().name(), "UNSUPPORTED");
    }

    @Test
    public void emptyPayloadProtocolReturnsEmpty() {
        DecodeResult r = manager.decode(binaryProfile, 0x01, new byte[0]);
        assertEquals(DecodeResult.Status.EMPTY, r.getStatus());
        assertEquals(r.getProtocolName(), "GATEWAY_HEART_BEAT");
    }

    @Test
    public void unexpectedBytesInEmptyProtocolIsFailed() {
        DecodeResult r = manager.decode(binaryProfile, 0x01, new byte[]{1});
        assertEquals(DecodeResult.Status.FAILED, r.getStatus());
    }

    @Test
    public void truncatedPayloadIsFailed() {
        DecodeResult r = manager.decode(binaryProfile, 0x63, new byte[]{1});
        assertEquals(DecodeResult.Status.FAILED, r.getStatus());
        assertTrue(r.getReason().contains("truncated"));
    }

    @Test
    public void encryptedPayloadIsUnsupported() {
        DecodeResult r = manager.decode(ProtocolTestSupport.profile(2, 1, 1), 0x63, new byte[]{1, 2});
        assertEquals(DecodeResult.Status.UNSUPPORTED, r.getStatus());
        assertTrue(r.getReason().contains("encrypted"));
    }

    @Test
    public void unsupportedProtocolVersionIsRejected() {
        DecodeResult r = manager.decode(ProtocolTestSupport.profile(2, 2, 0), 0x63, new byte[]{1, 2});
        assertEquals(DecodeResult.Status.UNSUPPORTED, r.getStatus());
    }

    @Test
    public void unsupportedEncodingIsRejected() {
        DecodeResult r = manager.decode(ProtocolTestSupport.profile(9, 1, 0), 0x63, new byte[]{1, 2});
        assertEquals(DecodeResult.Status.UNSUPPORTED, r.getStatus());
    }

    @Test
    public void oversizedPayloadIsFailed() {
        CodecProperties props = new CodecProperties();
        props.setMaxPayloadBytes(4);
        TransportEncoderManager limited = ProtocolTestSupport.manager(registry, props);
        DecodeResult r = limited.decode(binaryProfile, 0x63, new byte[]{1, 2, 3, 4, 5});
        assertEquals(DecodeResult.Status.FAILED, r.getStatus());
        assertTrue(r.getReason().contains("exceeds limit"));
    }

    @Test
    public void repeatCountBeyondLimitIsFailed() {
        CodecProperties props = new CodecProperties();
        props.setMaxRepeatItems(1);
        TransportEncoderManager limited = ProtocolTestSupport.manager(registry, props);
        byte[] payload = new byte[1 + 2 * 16 + 6];
        payload[0] = 2;
        Arrays.fill(payload, 1, payload.length, (byte) 0x11);
        DecodeResult r = limited.decode(binaryProfile, 0x0C, payload);
        assertEquals(DecodeResult.Status.FAILED, r.getStatus());
        assertTrue(r.getReason().contains("exceeds limit"));
    }
}
