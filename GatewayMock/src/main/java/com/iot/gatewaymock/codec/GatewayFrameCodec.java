package com.iot.gatewaymock.codec;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Arrays;

import com.iot.gatewaymock.model.TransportMessage;

/**
 * 自包含的网关帧与传输层编解码器（与 ProxyTcp V3 / 固件字节布局逐字节兼容）。
 *
 * <p>外层帧：{@code FF EE + 2 字节小端长度 + payload}；
 * payload：{@code 4 字节传输头 + 51 字节定长段 + serviceData + 1 字节 XOR CRC}。
 *
 * <p>传输头：{@code [0]=serviceDataEncoding(2)、[1]=transportVersion(2)、[2..3]=transportDataLength(小端)}。
 * 定长段偏移：deviceId(0,11)、nodeId(11,11)、time(22,6)、messageId(28,4)、serviceType(32)、
 * serviceVersion(33)、encoding(34)、protocolVersion(35)、encryption(36)、eventId(37,4)、token(41,10)。
 * 注意 messageId / eventId / 长度字段均为**小端**（尽管 ProxyTcp 的 Java 方法名带 Big）。
 */
public final class GatewayFrameCodec {

    public static final int FRAME_HEADER_SIZE = 4;
    public static final int TRANSPORT_HEAD_SIZE = 4;
    public static final int TRANSPORT_FIX_LENGTH = 51;
    public static final int LEGACY_TRANSPORT_FIX_LENGTH = 41;
    public static final int TOKEN_LENGTH = 10;
    public static final int TRANSPORT_DATA_ENCODING = 2;
    public static final int TRANSPORT_VERSION = 2;
    public static final int SERVICE_VERSION = 1;
    public static final int PROTOCOL_VERSION = 1;
    public static final int ENCRYPTION_NONE = 0;
    public static final int MAX_FRAME_LENGTH = 10 * 1024 * 1024;

    private static final byte[] EMPTY_TOKEN = new byte[TOKEN_LENGTH];

    private GatewayFrameCodec() {
    }

    /** 给 payload 加 FF EE 帧头与 2 字节小端长度；payload 末尾必须已含 CRC。 */
    public static byte[] wrapFrame(byte[] payload) {
        if (payload == null) {
            throw new IllegalArgumentException("payload must not be null");
        }
        if (payload.length > MAX_FRAME_LENGTH) {
            throw new IllegalArgumentException("payload too large: " + payload.length);
        }
        byte[] frame = new byte[FRAME_HEADER_SIZE + payload.length];
        frame[0] = (byte) 0xFF;
        frame[1] = (byte) 0xEE;
        frame[2] = (byte) (payload.length & 0xFF);
        frame[3] = (byte) ((payload.length >>> 8) & 0xFF);
        System.arraycopy(payload, 0, frame, FRAME_HEADER_SIZE, payload.length);
        return frame;
    }

    /** 阻塞读取一个完整帧，返回含 CRC 的 payload；EOF 返回 null。 */
    public static byte[] readFrame(InputStream in) throws IOException {
        byte[] header = new byte[FRAME_HEADER_SIZE];
        if (!readFully(in, header, true)) {
            return null;
        }
        if ((header[0] & 0xFF) != 0xFF || (header[1] & 0xFF) != 0xEE) {
            throw new IOException(String.format("invalid frame prefix: %02x %02x",
                    header[0] & 0xFF, header[1] & 0xFF));
        }
        int payloadLength = (header[2] & 0xFF) | ((header[3] & 0xFF) << 8);
        if (payloadLength > MAX_FRAME_LENGTH) {
            throw new IOException("frame too large: " + payloadLength);
        }
        byte[] payload = new byte[payloadLength];
        if (!readFully(in, payload, false)) {
            throw new EOFException("unexpected EOF while reading frame payload");
        }
        return payload;
    }

    private static boolean readFully(InputStream in, byte[] buffer, boolean allowEofAtStart)
            throws IOException {
        int offset = 0;
        while (offset < buffer.length) {
            int read = in.read(buffer, offset, buffer.length - offset);
            if (read < 0) {
                if (offset == 0 && allowEofAtStart) {
                    return false;
                }
                throw new EOFException("unexpected EOF after " + offset + " bytes");
            }
            offset += read;
        }
        return true;
    }

    /** 默认 V3 上行 payload（当前时间、encoding=2、token 全 0）。 */
    public static byte[] buildPayload(String deviceId, int serviceType, byte[] serviceData) {
        return buildPayload(deviceId, serviceType, serviceData, ProtocolCodec.ENCODING_BINARY,
                null, null, null);
    }

    public static byte[] buildPayload(String deviceId, int serviceType, byte[] serviceData,
                                      Integer eventId, Integer messageId) {
        return buildPayload(deviceId, serviceType, serviceData, ProtocolCodec.ENCODING_BINARY,
                eventId, messageId, null);
    }

    public static byte[] buildPayload(String deviceId, int serviceType, byte[] serviceData,
                                      int serviceDataEncoding, Integer eventId, Integer messageId) {
        return buildPayload(deviceId, serviceType, serviceData, serviceDataEncoding,
                eventId, messageId, null);
    }

    public static byte[] buildPayload(String deviceId, int serviceType, byte[] serviceData,
                                      Integer eventId, Integer messageId, byte[] token) {
        return buildPayload(deviceId, serviceType, serviceData, ProtocolCodec.ENCODING_BINARY,
                eventId, messageId, token);
    }

    /** 携带网关 token 的 V3 上行 payload；token 为 null 时填全 0。 */
    public static byte[] buildPayload(String deviceId, int serviceType, byte[] serviceData,
                                      int serviceDataEncoding, Integer eventId, Integer messageId,
                                      byte[] token) {
        return buildPayload(deviceId, "", currentTime6(), serviceType, SERVICE_VERSION,
                serviceDataEncoding, PROTOCOL_VERSION, ENCRYPTION_NONE,
                eventId == null ? 0 : eventId, messageId == null ? 0 : messageId,
                token, serviceData);
    }

    /** 指定传输层字段、时间取当前值。 */
    public static byte[] buildPayload(String deviceId, String nodeId,
                                      int serviceType, int serviceVersion,
                                      int serviceDataEncoding, int protocolVersion, int encryption,
                                      int eventId, int messageId, byte[] token, byte[] serviceData) {
        return buildPayload(deviceId, nodeId, currentTime6(), serviceType, serviceVersion,
                serviceDataEncoding, protocolVersion, encryption, eventId, messageId,
                token, serviceData);
    }

    /** 完全指定传输层字段的 V3 编码（时间 6 字节 YY MM DD HH MM SS）。 */
    public static byte[] buildPayload(String deviceId, String nodeId, byte[] time6,
                                      int serviceType, int serviceVersion,
                                      int serviceDataEncoding, int protocolVersion, int encryption,
                                      int eventId, int messageId, byte[] token, byte[] serviceData) {
        if (time6 == null || time6.length != 6) {
            throw new IllegalArgumentException("time6 must be exactly 6 bytes");
        }
        byte[] data = serviceData == null ? new byte[0] : serviceData;
        int transportLength = TRANSPORT_FIX_LENGTH + data.length;
        if (transportLength > 0xFFFF) {
            throw new IllegalArgumentException("serviceData too large: " + data.length);
        }

        byte[] payload = new byte[TRANSPORT_HEAD_SIZE + transportLength + 1];
        payload[0] = (byte) TRANSPORT_DATA_ENCODING;
        payload[1] = (byte) TRANSPORT_VERSION;
        payload[2] = (byte) (transportLength & 0xFF);
        payload[3] = (byte) ((transportLength >>> 8) & 0xFF);

        int o = TRANSPORT_HEAD_SIZE;
        writeAscii(payload, o, 11, deviceId);
        writeAscii(payload, o + 11, 11, nodeId);
        System.arraycopy(time6, 0, payload, o + 22, 6);
        writeInt32Little(payload, o + 28, messageId);
        payload[o + 32] = (byte) serviceType;
        payload[o + 33] = (byte) serviceVersion;
        payload[o + 34] = (byte) serviceDataEncoding;
        payload[o + 35] = (byte) protocolVersion;
        payload[o + 36] = (byte) encryption;
        writeInt32Little(payload, o + 37, eventId);
        byte[] effectiveToken = token == null ? EMPTY_TOKEN : token;
        if (effectiveToken.length != TOKEN_LENGTH) {
            throw new IllegalArgumentException("token must be exactly " + TOKEN_LENGTH + " bytes");
        }
        System.arraycopy(effectiveToken, 0, payload, o + 41, TOKEN_LENGTH);
        System.arraycopy(data, 0, payload, o + TRANSPORT_FIX_LENGTH, data.length);
        payload[payload.length - 1] = xorChecksum(payload, 0, payload.length - 1);
        return payload;
    }

    /** 解析 payload（含 CRC），并按 schema 解码业务字段；兼容旧版 41 字节定长段。 */
    public static TransportMessage decodePayload(byte[] payload, ProtocolCodec codec)
            throws IOException {
        if (payload == null
                || payload.length < TRANSPORT_HEAD_SIZE + LEGACY_TRANSPORT_FIX_LENGTH + 1) {
            throw new IOException("payload too short: " + (payload == null ? 0 : payload.length));
        }
        int transportEncoding = payload[0] & 0xFF;
        int transportVersion = payload[1] & 0xFF;
        int transportLength = (payload[2] & 0xFF) | ((payload[3] & 0xFF) << 8);
        int expectedLength = TRANSPORT_HEAD_SIZE + transportLength + 1;
        if (payload.length != expectedLength) {
            throw new IOException("payload length mismatch: expected " + expectedLength
                    + " but got " + payload.length);
        }
        if (xorChecksum(payload, 0, payload.length - 1) != payload[payload.length - 1]) {
            throw new IOException("CRC mismatch");
        }

        int fixedLength = transportVersion >= 2 ? TRANSPORT_FIX_LENGTH : LEGACY_TRANSPORT_FIX_LENGTH;
        if (transportLength < fixedLength) {
            throw new IOException("transport length too short: " + transportLength);
        }
        int o = TRANSPORT_HEAD_SIZE;
        int dataStart = o + fixedLength;
        int dataEnd = payload.length - 1;

        TransportMessage message = new TransportMessage();
        message.setTransportDataEncoding(transportEncoding);
        message.setTransportVersion(transportVersion);
        message.setTransportDataLength(transportLength);
        message.setDeviceId(readAscii(payload, o, 11));
        message.setNodeId(readAscii(payload, o + 11, 11));
        message.setMessageCreationTime(hex(payload, o + 22, 6));
        message.setMessageId(readInt32Little(payload, o + 28));
        message.setServiceType(payload[o + 32] & 0xFF);
        message.setServiceVersion(payload[o + 33] & 0xFF);
        message.setServiceDataEncoding(payload[o + 34] & 0xFF);
        message.setServiceDataProtocolVersion(payload[o + 35] & 0xFF);
        message.setServiceDataEncryption(payload[o + 36] & 0xFF);
        message.setEventId(readInt32Little(payload, o + 37));
        message.setToken(fixedLength == TRANSPORT_FIX_LENGTH
                ? Arrays.copyOfRange(payload, o + TRANSPORT_FIX_LENGTH - TOKEN_LENGTH,
                        o + TRANSPORT_FIX_LENGTH)
                : new byte[TOKEN_LENGTH]);
        message.setServiceData(Arrays.copyOfRange(payload, dataStart, dataEnd));
        message.setFrameLength(payload.length);
        message.setBusiness(codec.decode(message.getServiceType(),
                message.getServiceDataEncoding(), message.getServiceDataProtocolVersion(),
                message.getServiceDataEncryption(), message.getServiceData()));
        return message;
    }

    /** XOR CRC：覆盖 payload 除最后 1 字节外的全部字节（含 4 字节传输头）。 */
    public static byte xorChecksum(byte[] data, int offset, int length) {
        byte checksum = 0;
        for (int i = 0; i < length; i++) {
            checksum ^= data[offset + i];
        }
        return checksum;
    }

    private static void writeAscii(byte[] target, int offset, int length, String value) {
        byte[] bytes = (value == null ? "" : value).getBytes(StandardCharsets.US_ASCII);
        int n = Math.min(bytes.length, length);
        for (int i = 0; i < n; i++) {
            target[offset + i] = bytes[i];
        }
        for (int i = n; i < length; i++) {
            target[offset + i] = ' ';
        }
    }

    private static String readAscii(byte[] source, int offset, int length) {
        int end = offset + length;
        while (end > offset && (source[end - 1] == ' ' || source[end - 1] == 0)) {
            end--;
        }
        return new String(source, offset, end - offset, StandardCharsets.US_ASCII);
    }

    private static void writeInt32Little(byte[] target, int offset, int value) {
        target[offset] = (byte) (value & 0xFF);
        target[offset + 1] = (byte) ((value >>> 8) & 0xFF);
        target[offset + 2] = (byte) ((value >>> 16) & 0xFF);
        target[offset + 3] = (byte) ((value >>> 24) & 0xFF);
    }

    private static int readInt32Little(byte[] source, int offset) {
        return (source[offset] & 0xFF)
                | ((source[offset + 1] & 0xFF) << 8)
                | ((source[offset + 2] & 0xFF) << 16)
                | ((source[offset + 3] & 0xFF) << 24);
    }

    private static byte[] currentTime6() {
        LocalDateTime now = LocalDateTime.now();
        return new byte[] {
                (byte) (now.getYear() % 100), (byte) now.getMonthValue(), (byte) now.getDayOfMonth(),
                (byte) now.getHour(), (byte) now.getMinute(), (byte) now.getSecond()
        };
    }

    private static String hex(byte[] data, int offset, int length) {
        char[] digits = "0123456789abcdef".toCharArray();
        char[] out = new char[length * 2];
        for (int i = 0; i < length; i++) {
            int v = data[offset + i] & 0xFF;
            out[i * 2] = digits[v >>> 4];
            out[i * 2 + 1] = digits[v & 0x0F];
        }
        return new String(out);
    }
}
