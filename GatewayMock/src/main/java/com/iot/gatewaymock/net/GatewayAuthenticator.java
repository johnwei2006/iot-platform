package com.iot.gatewaymock.net;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.iot.gatewaymock.codec.GatewayFrameCodec;
import com.iot.gatewaymock.codec.ProtocolCodec;
import com.iot.gatewaymock.config.GatewayConfig;
import com.iot.gatewaymock.model.TransportMessage;

/** 网关认证：master token 直通，或 0x69 请求 / 0x6A 响应握手取 4 字节 token。 */
public final class GatewayAuthenticator {

    public static final int AUTH_REQUEST = 105;
    public static final int AUTH_RESPONSE = 106;
    public static final int SUCCESS = 0;
    public static final int UNKNOWN_DEVICE = 1;
    public static final int INVALID_SECRET = 2;
    public static final int ERROR = 3;

    private static final Logger log = LoggerFactory.getLogger(GatewayAuthenticator.class);
    private static final byte[] ZERO_TOKEN = new byte[GatewayFrameCodec.TOKEN_LENGTH];
    private static final SecureRandom RANDOM = new SecureRandom();

    private final GatewayConfig config;
    private final AtomicInteger messageSequence = new AtomicInteger(1);

    public GatewayAuthenticator(GatewayConfig config) {
        this.config = config;
    }

    /** 返回当前会话应使用的 token；不打印 token 全文。 */
    public byte[] authenticate(GatewayConnection connection) throws IOException, AuthException {
        if (config.getMasterToken() != null) {
            byte[] token = parseToken(config.getMasterToken());
            log.info("authenticated with master token ({} bytes)", token.length);
            return token;
        }
        if (config.getAuthSecret() == null) {
            throw new AuthException(ERROR, "no auth secret configured");
        }

        int messageId = messageSequence.getAndIncrement();
        int eventId = randomEventId(messageId);
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<byte[]> tokenRef = new AtomicReference<>();
        AtomicInteger resultRef = new AtomicInteger(-1);
        Consumer<TransportMessage> listener = message -> {
            if (message.getServiceType() != AUTH_RESPONSE
                    || message.getMessageId() != messageId
                    || message.getEventId() != eventId) {
                return;
            }
            byte[] data = message.getServiceData();
            if (data.length > 0) {
                resultRef.set(data[0] & 0xFF);
                if (resultRef.get() == SUCCESS && data.length >= 1 + GatewayFrameCodec.TOKEN_LENGTH) {
                    tokenRef.set(Arrays.copyOfRange(data, 1, 1 + GatewayFrameCodec.TOKEN_LENGTH));
                }
            }
            latch.countDown();
        };

        connection.addListener(listener);
        try {
            byte[] secret = config.getAuthSecret().getBytes(StandardCharsets.US_ASCII);
            byte[] payload = GatewayFrameCodec.buildPayload(config.getDeviceId(), AUTH_REQUEST,
                    secret, ProtocolCodec.ENCODING_BINARY, eventId, messageId, ZERO_TOKEN);
            connection.send(payload);
            if (!latch.await(config.getAuthTimeoutMs(), TimeUnit.MILLISECONDS)) {
                throw new AuthException(ERROR, "auth response timeout after "
                        + config.getAuthTimeoutMs() + "ms");
            }
            int result = resultRef.get();
            if (result != SUCCESS || tokenRef.get() == null) {
                throw new AuthException(result < 0 ? ERROR : result,
                        "auth rejected, code=" + result + " (" + describe(result) + ")");
            }
            log.info("authenticated with pre-shared key, token refreshed");
            return tokenRef.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AuthException(ERROR, "interrupted while waiting auth response");
        } finally {
            connection.removeListener(listener);
        }
    }

    /** 认证 eventId 独立于传输 messageId，取正整数且保证与本次 messageId 不同。 */
    private static int randomEventId(int messageId) {
        int eventId = RANDOM.nextInt(Integer.MAX_VALUE - 1) + 1;
        return eventId == messageId ? eventId % Integer.MAX_VALUE + 1 : eventId;
    }

    public static byte[] parseToken(String raw) {
        if (raw == null || raw.isEmpty()) {
            throw new IllegalArgumentException("token must not be empty");
        }
        if (raw.length() == GatewayFrameCodec.TOKEN_LENGTH * 2
                && raw.chars().allMatch(c -> Character.digit(c, 16) >= 0)) {
            byte[] out = new byte[GatewayFrameCodec.TOKEN_LENGTH];
            for (int i = 0; i < out.length; i++) {
                out[i] = (byte) ((Character.digit(raw.charAt(i * 2), 16) << 4)
                        | Character.digit(raw.charAt(i * 2 + 1), 16));
            }
            return out;
        }
        byte[] ascii = raw.getBytes(StandardCharsets.US_ASCII);
        if (ascii.length != GatewayFrameCodec.TOKEN_LENGTH) {
            throw new IllegalArgumentException("token must be 4 ASCII chars or 8 hex chars");
        }
        return ascii;
    }

    public static String describe(int code) {
        switch (code) {
            case SUCCESS: return "success";
            case UNKNOWN_DEVICE: return "unknown device";
            case INVALID_SECRET: return "invalid secret";
            case ERROR: return "server error";
            default: return "unknown";
        }
    }

    /** 认证失败：code 为 0x6A 结果码或本地错误码。 */
    public static final class AuthException extends Exception {
        private static final long serialVersionUID = 1L;
        private final int code;

        public AuthException(int code, String message) {
            super(message);
            this.code = code;
        }

        public int getCode() {
            return code;
        }
    }
}
