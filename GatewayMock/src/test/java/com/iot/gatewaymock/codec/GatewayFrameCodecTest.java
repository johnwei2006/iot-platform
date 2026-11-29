package com.iot.gatewaymock.codec;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;

import org.junit.jupiter.api.Test;

import com.iot.gatewaymock.model.TransportMessage;

/** 逐字节锁定与 ProxyTcp V3 / 固件互通所需的帧布局、字节序与 CRC。 */
public class GatewayFrameCodecTest {

    private static final byte[] TIME6 = { 26, 11, 29, 10, 30, 45 };
    private static final byte[] TOKEN = { 1, 2, 3, 4, 5, 6, 7, 8, 9, 10 };

    @Test
    public void v3LayoutIsLittleEndianWithTokenAtTail() throws Exception {
        byte[] data = { 1, 9 };
        byte[] payload = GatewayFrameCodec.buildPayload("30410007102", "", TIME6,
                101, 1, ProtocolCodec.ENCODING_BINARY,
                ProtocolCodec.PROTOCOL_VERSION_1, ProtocolCodec.ENCRYPTION_NONE,
                0x05060708, 0x01020304, TOKEN, data);

        assertEquals(2, payload[0]);
        assertEquals(2, payload[1]);
        assertEquals(53, (payload[2] & 0xFF) | ((payload[3] & 0xFF) << 8));

        int o = 4;
        assertArrayEquals(new byte[] { 4, 3, 2, 1 }, Arrays.copyOfRange(payload, o + 28, o + 32));
        assertEquals(101, payload[o + 32] & 0xFF);
        assertArrayEquals(new byte[] { 8, 7, 6, 5 }, Arrays.copyOfRange(payload, o + 37, o + 41));
        assertArrayEquals(TOKEN, Arrays.copyOfRange(payload, o + 41, o + 51));
        assertArrayEquals(data, Arrays.copyOfRange(payload, o + 51, o + 53));
        assertEquals(GatewayFrameCodec.xorChecksum(payload, 0, payload.length - 1),
                payload[payload.length - 1]);

        TransportMessage message = GatewayFrameCodec.decodePayload(payload, new ProtocolCodec());
        assertEquals("30410007102", message.getDeviceId());
        assertEquals(0x01020304, message.getMessageId());
        assertEquals(0x05060708, message.getEventId());
        assertArrayEquals(TOKEN, message.getToken());
        assertArrayEquals(data, message.getServiceData());
        assertEquals(101, message.getServiceType());
        assertEquals(DecodeResult.Status.OK, message.getBusiness().getStatus());
        assertEquals(1, message.getBusiness().getBusiness().path("appType").asInt());
    }

    @Test
    public void frameLengthIsLittleEndianAndStreamReadHandlesTwoFrames() throws Exception {
        byte[] payload = GatewayFrameCodec.buildPayload("30410007102", 101, new byte[] { 1, 9 },
                7, 9, TOKEN);
        byte[] frame = GatewayFrameCodec.wrapFrame(payload);
        assertEquals(0xFF, frame[0] & 0xFF);
        assertEquals(0xEE, frame[1] & 0xFF);
        assertEquals(payload.length, (frame[2] & 0xFF) | ((frame[3] & 0xFF) << 8));

        ByteArrayInputStream in = new ByteArrayInputStream(concat(frame, frame));
        assertArrayEquals(payload, GatewayFrameCodec.readFrame(in));
        assertArrayEquals(payload, GatewayFrameCodec.readFrame(in));
        assertNull(GatewayFrameCodec.readFrame(in));
    }

    @Test
    public void corruptedCrcAndLengthMismatchAreRejected() throws Exception {
        ProtocolCodec codec = new ProtocolCodec();
        byte[] payload = GatewayFrameCodec.buildPayload("30410007102", 101, new byte[] { 1, 9 },
                null, null, TOKEN);

        byte[] corrupted = payload.clone();
        corrupted[corrupted.length - 1] ^= 0x01;
        IOException crcError = assertThrows(IOException.class,
                () -> GatewayFrameCodec.decodePayload(corrupted, codec));
        assertTrue(crcError.getMessage().contains("CRC"));

        IOException truncated = assertThrows(IOException.class,
                () -> GatewayFrameCodec.decodePayload(Arrays.copyOf(payload, payload.length - 1), codec));
        assertTrue(truncated.getMessage().contains("mismatch")
                || truncated.getMessage().contains("short"));
    }

    @Test
    public void legacy41ByteTransportParsesWithZeroToken() throws Exception {
        byte[] data = { 7 };
        int transportLength = GatewayFrameCodec.LEGACY_TRANSPORT_FIX_LENGTH + data.length;
        byte[] payload = new byte[4 + transportLength + 1];
        payload[0] = 2;
        payload[1] = 1;
        payload[2] = (byte) transportLength;
        payload[3] = (byte) (transportLength >>> 8);
        int o = 4;
        System.arraycopy("30410007102".getBytes("US-ASCII"), 0, payload, o, 11);
        for (int i = o + 11; i < o + 22; i++) {
            payload[i] = ' ';
        }
        payload[o + 22] = 26;
        payload[o + 23] = 11;
        payload[o + 28] = 42;
        payload[o + 32] = 1;
        payload[o + 34] = 2;
        payload[o + 35] = 1;
        payload[o + 37] = 43;
        payload[o + 41] = data[0];
        payload[payload.length - 1] = GatewayFrameCodec.xorChecksum(payload, 0, payload.length - 1);

        TransportMessage message = GatewayFrameCodec.decodePayload(payload, new ProtocolCodec());
        assertNotNull(message);
        assertEquals(1, message.getTransportVersion());
        assertEquals(42, message.getMessageId());
        assertEquals(43, message.getEventId());
        assertArrayEquals(new byte[10], message.getToken());
        assertArrayEquals(data, message.getServiceData());
    }

    private static byte[] concat(byte[] a, byte[] b) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(a.length + b.length);
        out.write(a, 0, a.length);
        out.write(b, 0, b.length);
        return out.toByteArray();
    }
}
