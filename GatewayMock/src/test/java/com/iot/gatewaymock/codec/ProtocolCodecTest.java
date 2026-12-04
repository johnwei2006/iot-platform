package com.iot.gatewaymock.codec;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.gatewaymock.model.TransportMessage;


public class ProtocolCodecTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    public void loadsAll37Protocols() {
        ProtocolCodec codec = new ProtocolCodec();
        assertEquals(37, codec.size());
        assertNotNull(codec.protocol(1));
        assertNotNull(codec.protocol(3));
        assertNotNull(codec.protocol(101));
        assertEquals(codec.name(101), "GATEWAY_REBOOT");
        assertEquals(codec.direction(101), "downlink");
    }

    @Test
    public void everySupportedProtocolRoundTrips() {
        ProtocolCodec codec = new ProtocolCodec();
        List<ServiceCase> cases = codec.allCases();
        assertEquals(37, cases.size());

        for (ServiceCase testCase : cases) {
            int type = testCase.getServiceType();
            JsonNode sample = testCase.getSample();
            if (testCase.isUnsupported()) {
                DecodeResult result = codec.decode(type, ProtocolCodec.ENCODING_BINARY,
                        ProtocolCodec.PROTOCOL_VERSION_1, ProtocolCodec.ENCRYPTION_NONE,
                        new byte[] {1, 2, 3});
                assertEquals(DecodeResult.Status.UNSUPPORTED, result.getStatus(),
                        type + " should be unsupported");
                try {
                    codec.encode(type, sample);
                    fail("unsupported " + type + " should not encode");
                } catch (IllegalArgumentException expected) {
                    assertTrue(expected.getMessage().contains("no field schema"));
                }
                continue;
            }

            byte[] encoded = codec.encode(type, sample);
            DecodeResult decoded = codec.decode(type, ProtocolCodec.ENCODING_BINARY,
                    ProtocolCodec.PROTOCOL_VERSION_1, ProtocolCodec.ENCRYPTION_NONE, encoded);
            assertTrue(decoded.isSuccess(),
                    type + " " + testCase.getName() + " decode failed: " + decoded);
            byte[] reEncoded = codec.encode(type, decoded.getBusiness());
            assertArrayEquals(encoded, reEncoded,
                    type + " " + testCase.getName() + " not byte-stable");
        }
    }

    @Test
    public void emptyProtocolsEncodeZeroBytes() {
        ProtocolCodec codec = new ProtocolCodec();
        int emptyCount = 0;
        for (ServiceCase testCase : codec.allCases()) {
            if (testCase.isUnsupported()) {
                continue;
            }
            JsonNode protocol = codec.protocol(testCase.getServiceType());
            if (protocol.path("fields").size() == 0) {
                emptyCount++;
                assertEquals(0, codec.encode(testCase.getServiceType(), testCase.getSample()).length);
                DecodeResult decoded = codec.decode(testCase.getServiceType(),
                        ProtocolCodec.ENCODING_BINARY, ProtocolCodec.PROTOCOL_VERSION_1,
                        ProtocolCodec.ENCRYPTION_NONE, new byte[0]);
                assertEquals(DecodeResult.Status.EMPTY, decoded.getStatus());
                assertNotNull(decoded.getBusiness());
            }
        }
        assertTrue(emptyCount > 0, "schema should contain empty protocols");
    }

    @Test
    public void jsonEncodingPassesThrough() throws Exception {
        ProtocolCodec codec = new ProtocolCodec();
        JsonNode sample = codec.sample(101);
        byte[] json = MAPPER.writeValueAsBytes(sample);
        DecodeResult decoded = codec.decode(101, ProtocolCodec.ENCODING_JSON,
                ProtocolCodec.PROTOCOL_VERSION_1, ProtocolCodec.ENCRYPTION_NONE, json);
        assertEquals(DecodeResult.Status.OK, decoded.getStatus());
        assertEquals(1, decoded.getBusiness().path("appType").asInt());
        assertEquals(1, decoded.getBusiness().path("action").asInt());
    }

    @Test
    public void sensorReportSampleUsesValidReadings() {
        ProtocolCodec codec = new ProtocolCodec();
        JsonNode sample = codec.sample(24);

        assertEquals(0, sample.path("sensors").path(0).path("channelResult").asInt());
        assertEquals(235, sample.path("sensors").path(0).path("sensorValue").asInt());

        byte[] encoded = codec.encode(24, sample);
        assertEquals(25, encoded.length);
        assertEquals(0, encoded[20] & 0xFF);
        assertEquals(0, encoded[21] & 0xFF);
        assertEquals(0, encoded[22] & 0xFF);
        assertEquals(0, encoded[23] & 0xFF);
        assertEquals(0xEB, encoded[24] & 0xFF);
    }

    @Test
    public void unsupportedEncodingVersionAndEncryptionAreReported() {
        ProtocolCodec codec = new ProtocolCodec();
        byte[] sample = codec.encode(101, codec.sample(101));
        assertEquals(DecodeResult.Status.UNSUPPORTED,
                codec.decode(101, 9, 1, 0, sample).getStatus());
        assertEquals(DecodeResult.Status.UNSUPPORTED,
                codec.decode(101, 2, 2, 0, sample).getStatus());
        assertEquals(DecodeResult.Status.UNSUPPORTED,
                codec.decode(101, 2, 1, 1, sample).getStatus());
    }

    @Test
    public void serviceAckIsRecognizedAsEmpty() {
        ProtocolCodec codec = new ProtocolCodec();
        DecodeResult result = codec.decode(0, ProtocolCodec.ENCODING_BINARY,
                ProtocolCodec.PROTOCOL_VERSION_1, ProtocolCodec.ENCRYPTION_NONE,
                new byte[0]);
        assertEquals(DecodeResult.Status.EMPTY, result.getStatus());
        assertEquals(codec.name(0), "SERVICE_ACK");
        assertEquals(codec.direction(0), "downlink");
    }

    @Test
    public void unknownServiceTypeIsUnsupported() {
        ProtocolCodec codec = new ProtocolCodec();
        DecodeResult result = codec.decode(0x02, ProtocolCodec.ENCODING_BINARY,
                ProtocolCodec.PROTOCOL_VERSION_1, ProtocolCodec.ENCRYPTION_NONE,
                new byte[] {1});
        assertEquals(DecodeResult.Status.UNSUPPORTED, result.getStatus());
        try {
            codec.encode(0x02, MAPPER.createObjectNode());
            fail("unknown serviceType should not encode");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("unknown serviceType"));
        }
    }

    @Test
    public void frameRoundTripAndCorruptionAreRejected() throws Exception {
        ProtocolCodec codec = new ProtocolCodec();
        byte[] serviceData = codec.encode(101, codec.sample(101));
        byte[] payload = GatewayFrameCodec.buildPayload("30261203001", 101, serviceData, 7, 9);
        byte[] frame = GatewayFrameCodec.wrapFrame(payload);

        ByteArrayInputStream in = new ByteArrayInputStream(concat(frame, frame));
        byte[] first = GatewayFrameCodec.readFrame(in);
        byte[] second = GatewayFrameCodec.readFrame(in);
        assertArrayEquals(payload, first);
        assertArrayEquals(payload, second);
        assertEquals(null, GatewayFrameCodec.readFrame(in));

        TransportMessage message = GatewayFrameCodec.decodePayload(payload, codec);
        assertEquals(message.getDeviceId(), "30261203001");
        assertEquals(101, message.getServiceType());
        assertEquals(7, message.getEventId());
        assertEquals(9, message.getMessageId());
        assertEquals(1, message.getBusiness().getBusiness().path("appType").asInt());

        byte[] corrupted = payload.clone();
        corrupted[corrupted.length - 1] ^= 0x01;
        try {
            GatewayFrameCodec.decodePayload(corrupted, codec);
            fail("corrupted CRC should be rejected");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("CRC"));
        }

        try {
            GatewayFrameCodec.decodePayload(java.util.Arrays.copyOf(payload, payload.length - 2), codec);
            fail("truncated payload should be rejected");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("mismatch")
                    || expected.getMessage().contains("too short"));
        }
    }

    @Test
    public void jsonFrameCarriesEncodingOne() throws Exception {
        ProtocolCodec codec = new ProtocolCodec();
        byte[] json = MAPPER.writeValueAsBytes(codec.sample(101));
        byte[] payload = GatewayFrameCodec.buildPayload("30261203001", 101, json,
                ProtocolCodec.ENCODING_JSON, 11, 22);
        TransportMessage message = GatewayFrameCodec.decodePayload(payload, codec);
        assertEquals(101, message.getServiceType());
        assertEquals(ProtocolCodec.ENCODING_JSON, message.getServiceDataEncoding());
        assertEquals(DecodeResult.Status.OK, message.getBusiness().getStatus());
        assertEquals(1, message.getBusiness().getBusiness().path("appType").asInt());
    }

    @Test
    public void emptyPayloadDecodeIsNotSuccessForEmptyProtocolWithData() {
        ProtocolCodec codec = new ProtocolCodec();
        DecodeResult result = codec.decode(1, ProtocolCodec.ENCODING_BINARY,
                ProtocolCodec.PROTOCOL_VERSION_1, ProtocolCodec.ENCRYPTION_NONE,
                new byte[] {1, 2});
        assertEquals(DecodeResult.Status.FAILED, result.getStatus());
        assertFalse(result.isSuccess());
    }

    private static byte[] concat(byte[] a, byte[] b) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(a.length + b.length);
        out.write(a, 0, a.length);
        out.write(b, 0, b.length);
        return out.toByteArray();
    }
}
