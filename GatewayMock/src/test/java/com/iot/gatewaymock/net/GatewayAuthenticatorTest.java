package com.iot.gatewaymock.net;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import com.iot.gatewaymock.codec.GatewayFrameCodec;
import com.iot.gatewaymock.codec.ProtocolCodec;
import com.iot.gatewaymock.config.GatewayConfig;
import com.iot.gatewaymock.model.TransportMessage;

public class GatewayAuthenticatorTest {

    private static final byte[] TOKEN = { 9, 8, 7, 6, 5, 4, 3, 2, 1, 0 };

    @Test
    public void parsesAsciiAndHexTokens() {
        assertArrayEquals("MASTER0001".getBytes(StandardCharsets.US_ASCII),
                GatewayAuthenticator.parseToken("MASTER0001"));
        assertArrayEquals("MASTER0001".getBytes(StandardCharsets.US_ASCII),
                GatewayAuthenticator.parseToken("4d415354455230303031"));
        assertThrows(IllegalArgumentException.class, () -> GatewayAuthenticator.parseToken("short"));
    }

    @Test
    public void masterTokenSkipsHandshake() throws Exception {
        GatewayConfig config = new GatewayConfig();
        config.setMasterToken("MASTER0001");
        FakeConnection connection = new FakeConnection();

        byte[] token = new GatewayAuthenticator(config).authenticate(connection);

        assertArrayEquals("MASTER0001".getBytes(StandardCharsets.US_ASCII), token);
        assertTrue(connection.sent.isEmpty(), "master token must not send 0x69");
    }

    @Test
    public void secretHandshakeReadsTokenFromAuthResponse() throws Exception {
        GatewayConfig config = authConfig();
        FakeConnection connection = new FakeConnection();
        ProtocolCodec codec = new ProtocolCodec();
        connection.sendHook = payload -> {
            try {
                TransportMessage request = GatewayFrameCodec.decodePayload(payload, codec);
                assertEquals(GatewayAuthenticator.AUTH_REQUEST, request.getServiceType());
                assertNotEquals(request.getMessageId(), request.getEventId());
                byte[] data = new byte[11];
                data[0] = GatewayAuthenticator.SUCCESS;
                System.arraycopy(TOKEN, 0, data, 1, TOKEN.length);
                byte[] response = GatewayFrameCodec.buildPayload(config.getDeviceId(),
                        GatewayAuthenticator.AUTH_RESPONSE, data,
                        ProtocolCodec.ENCODING_BINARY,
                        request.getEventId(), request.getMessageId(), new byte[10]);
                connection.deliver(GatewayFrameCodec.decodePayload(response, codec));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        };

        assertArrayEquals(TOKEN, new GatewayAuthenticator(config).authenticate(connection));
        assertEquals(0, connection.listeners.size(), "temporary auth listener must be removed");
    }

    @Test
    public void rejectedSecretReportsResultCode() throws Exception {
        GatewayConfig config = authConfig();
        FakeConnection connection = new FakeConnection();
        ProtocolCodec codec = new ProtocolCodec();
        connection.sendHook = payload -> {
            try {
                TransportMessage request = GatewayFrameCodec.decodePayload(payload, codec);
                byte[] response = GatewayFrameCodec.buildPayload(config.getDeviceId(),
                        GatewayAuthenticator.AUTH_RESPONSE,
                        new byte[] { GatewayAuthenticator.INVALID_SECRET },
                        ProtocolCodec.ENCODING_BINARY,
                        request.getEventId(), request.getMessageId(), new byte[10]);
                connection.deliver(GatewayFrameCodec.decodePayload(response, codec));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        };

        GatewayAuthenticator.AuthException error = assertThrows(
                GatewayAuthenticator.AuthException.class,
                () -> new GatewayAuthenticator(config).authenticate(connection));
        assertEquals(GatewayAuthenticator.INVALID_SECRET, error.getCode());
    }

    @Test
    public void authResponseWithMismatchedEventIdIsIgnored() throws Exception {
        GatewayConfig config = authConfig();
        config.setAuthTimeoutMs(80);
        FakeConnection connection = new FakeConnection();
        ProtocolCodec codec = new ProtocolCodec();
        connection.sendHook = payload -> {
            try {
                TransportMessage request = GatewayFrameCodec.decodePayload(payload, codec);
                byte[] data = new byte[11];
                data[0] = GatewayAuthenticator.SUCCESS;
                System.arraycopy(TOKEN, 0, data, 1, TOKEN.length);
                byte[] response = GatewayFrameCodec.buildPayload(config.getDeviceId(),
                        GatewayAuthenticator.AUTH_RESPONSE, data,
                        ProtocolCodec.ENCODING_BINARY,
                        request.getEventId() + 1, request.getMessageId(), new byte[10]);
                connection.deliver(GatewayFrameCodec.decodePayload(response, codec));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        };

        GatewayAuthenticator.AuthException error = assertThrows(
                GatewayAuthenticator.AuthException.class,
                () -> new GatewayAuthenticator(config).authenticate(connection));
        assertEquals(GatewayAuthenticator.ERROR, error.getCode());
    }

    private static GatewayConfig authConfig() {
        GatewayConfig config = new GatewayConfig();
        config.setAuthSecret("secret");
        config.setAuthTimeoutMs(1_000);
        return config;
    }
}
