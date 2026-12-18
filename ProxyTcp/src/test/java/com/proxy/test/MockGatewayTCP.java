package com.proxy.test;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.launcher.TestIdentifier;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;
import org.junit.platform.launcher.listeners.TestExecutionSummary;

import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.proxy.test.protocol.MockDecodeResult;
import com.proxy.test.protocol.MockProtocolCodec;
import com.proxy.test.protocol.MockProtocolCodecTest;
import com.proxy.test.protocol.MockServiceCase;

/**
 * 模拟设备 TCP 客户端。
 *
 * <p>既可以作为测试 API 使用（sendService / sendAllServices / awaitMessage），
 * 也可以直接运行 main：
 *
 * <pre>
 * MockGatewayTCP                 无参数 / --test：运行内置完整测试套件
 * MockGatewayTCP --live          连接本机 50001，发送全部 38 类业务并等待下行
 * MockGatewayTCP [host] [port] [--all] [--type=101] [--json={...}]
 *               [--listen=30] [--gateway-id=30261203001]
 *               [--auth-secret=secret | --token=hex]
 * </pre>
 *
 * <p>发送：按 protocol-schemas.json 编码业务字段，经 TransportDataEncoder 组装
 * 4 字节传输头 + 41 字节 transport + serviceData + CRC，再包 FF EE 帧。
 * 接收：独立线程按帧读取，校验 CRC，解析 transport 与业务字段并打印。
 */
public class MockGatewayTCP implements Closeable {

    private static final int DEFAULT_PORT = 50001;
    private static final String DEFAULT_GATEWAY_ID = "30261203001";
    private static final int MAX_RECEIVE_QUEUE = 256;
    private static final int RECEIVE_TIMEOUT_MS = 5000;
    private static final int DEFAULT_LISTEN_SECONDS = 20;
    private static final int SERVICE_TYPE_GATEWAY_AUTH_REQUEST = 105;  // 0x69
    private static final int SERVICE_TYPE_GATEWAY_AUTH_RESPONSE = 106; // 0x6A
    private static final int GATEWAY_TOKEN_LENGTH = 4;

    private static final Class<?>[] BUILTIN_TEST_CLASSES = {
            MockProtocolCodecTest.class,
            ProtocolSchemaSyncTest.class,
            MockGatewayTcpNettyE2ETest.class
    };

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final MockProtocolCodec codec;
    private final BlockingQueue<MockTransportMessage> received =
            new LinkedBlockingQueue<MockTransportMessage>(MAX_RECEIVE_QUEUE);
    private final Object sendLock = new Object();
    private final AtomicInteger eventSequence = new AtomicInteger(1000);
    private final AtomicInteger messageSequence = new AtomicInteger(1);
    private final AtomicLong receiveCount = new AtomicLong();

    private volatile Socket socket;
    private volatile OutputStream out;
    private volatile InputStream in;
    private volatile boolean connected;
    private volatile Thread receiveThread;
    private volatile String gatewayId = DEFAULT_GATEWAY_ID;
    private volatile byte[] authToken;

    public MockGatewayTCP() {
        this(new MockProtocolCodec());
    }

    public MockGatewayTCP(MockProtocolCodec codec) {
        if (codec == null) {
            throw new IllegalArgumentException("codec must not be null");
        }
        this.codec = codec;
    }

    public MockProtocolCodec getCodec() {
        return codec;
    }

    public void setGatewayId(String gatewayId) {
        if (gatewayId != null && gatewayId.length() > 0) {
            this.gatewayId = gatewayId;
        }
    }

    public String getGatewayId() {
        return gatewayId;
    }

    public void setAuthToken(byte[] token) {
        this.authToken = token == null ? null : Arrays.copyOf(token, token.length);
    }

    public byte[] getAuthToken() {
        return authToken == null ? null : Arrays.copyOf(authToken, authToken.length);
    }

    /**
     * 按网关认证协议先发 0x69（serviceData=预共享密钥 ASCII，token 全 0），
     * 等待 0x6A 响应并提取 token 作为后续业务上行的认证凭据。
     *
     * @return true=认证成功且 token 已写入；false=设备未注册/密钥错误/超时
     */
    public boolean authenticate(String secret, long timeoutMillis) throws Exception {
        if (!connected) {
            throw new IOException("not connected");
        }
        if (secret == null || secret.isEmpty()) {
            throw new IllegalArgumentException("auth secret is required");
        }
        drainMessages();
        byte[] secretBytes = secret.getBytes(StandardCharsets.US_ASCII);
        byte[] payload = MockFrameCodec.buildPayload(gatewayId, SERVICE_TYPE_GATEWAY_AUTH_REQUEST,
                secretBytes, MockProtocolCodec.ENCODING_BINARY, null, null, null);
        writeFrame(payload);
        System.out.println("[MockGatewayTCP] sent 0x69 GATEWAY_AUTH_REQUEST secret=" + secretBytes.length + " bytes");

        long deadline = System.currentTimeMillis() + Math.max(1L, timeoutMillis);
        while (System.currentTimeMillis() < deadline) {
            MockTransportMessage msg = awaitMessage(
                    Math.max(1L, Math.min(deadline - System.currentTimeMillis(), 500L)));
            if (msg == null || msg.getServiceType() != SERVICE_TYPE_GATEWAY_AUTH_RESPONSE) {
                continue;
            }
            byte[] data = msg.getServiceData();
            int result = data == null || data.length == 0 ? -1 : (data[0] & 0xFF);
            if (result != 0) {
                System.err.println("[MockGatewayTCP] gateway auth FAILED: result=" + result
                        + " (1=UNKNOWN_GATEWAY, 2=INVALID_SECRET, 3=ERROR)");
                return false;
            }
            if (data.length < 1 + GATEWAY_TOKEN_LENGTH) {
                System.err.println("[MockGatewayTCP] gateway auth response missing token, dataLen=" + data.length);
                return false;
            }
            authToken = Arrays.copyOfRange(data, 1, 1 + GATEWAY_TOKEN_LENGTH);
            System.out.println("[MockGatewayTCP] gateway auth SUCCESS, token(hex)=" + toHex(authToken));
            return true;
        }
        System.err.println("[MockGatewayTCP] gateway auth response timeout");
        return false;
    }

    /** 解析 --token：支持 4 字符 ASCII 或 8 位十六进制。 */
    private static byte[] parseGatewayToken(String value) {
        String v = value.trim();
        if (v.length() == GATEWAY_TOKEN_LENGTH * 2 && v.matches("(?i)[0-9a-f]+")) {
            byte[] token = new byte[GATEWAY_TOKEN_LENGTH];
            for (int i = 0; i < GATEWAY_TOKEN_LENGTH; i++) {
                token[i] = (byte) Integer.parseInt(v.substring(i * 2, i * 2 + 2), 16);
            }
            return token;
        }
        byte[] ascii = v.getBytes(StandardCharsets.US_ASCII);
        if (ascii.length != GATEWAY_TOKEN_LENGTH) {
            throw new IllegalArgumentException("token must be 4 ASCII chars or 8 hex chars: " + value);
        }
        return ascii;
    }

    /**
     * 建立 TCP 连接并启动接收线程。
     */
    public void connect(String host, int port) throws IOException {
        if (connected) {
            throw new IOException("already connected");
        }
        Socket newSocket = new Socket();
        newSocket.setTcpNoDelay(true);
        newSocket.connect(new InetSocketAddress(host, port), RECEIVE_TIMEOUT_MS);
        this.socket = newSocket;
        this.in = newSocket.getInputStream();
        this.out = newSocket.getOutputStream();
        this.connected = true;
        startReceiveThread();
        System.out.println("[MockGatewayTCP] connected to " + host + ":" + port
                + ", localPort=" + newSocket.getLocalPort());
    }

    public boolean isConnected() {
        return connected;
    }

    public int getLocalPort() {
        Socket s = socket;
        return s == null ? -1 : s.getLocalPort();
    }

    private void startReceiveThread() {
        receiveThread = new Thread(new Runnable() {
            @Override
            public void run() {
                receiveLoop();
            }
        }, "gateway-mock-tcp-receiver");
        receiveThread.setDaemon(true);
        receiveThread.start();
    }

    private void receiveLoop() {
        while (connected) {
            try {
                byte[] payload = MockFrameCodec.readFrame(in);
                if (payload == null) {
                    break;
                }
                MockTransportMessage message = MockFrameCodec.decodePayload(payload, codec);
                receiveCount.incrementAndGet();
                if (!received.offer(message)) {
                    System.err.println("[MockGatewayTCP] receive queue full, drop serviceType="
                            + message.getServiceType());
                }
                printBusiness(message);
            } catch (IOException e) {
                if (!connected) {
                    break;
                }
                System.err.println("[MockGatewayTCP] receive/frame error: " + e.getMessage());
                // 帧头/长度错误后流已无法保证对齐，退出接收线程；业务解码错误已在
                // decodePayload 内转成 MockDecodeResult，不会走到这里。
                break;
            } catch (Exception e) {
                System.err.println("[MockGatewayTCP] decode error: " + e.getMessage());
            }
        }
        if (connected) {
            System.err.println("[MockGatewayTCP] receive loop stopped");
        }
    }

    /**
     * 按 schema 编码并发送一条结构化业务报文（二进制 encoding=2）。
     */
    public MockTransportMessage sendService(int serviceType, JsonNode decoded) throws Exception {
        byte[] serviceData = codec.encode(serviceType, decoded);
        return sendRawService(serviceType, serviceData, MockProtocolCodec.ENCODING_BINARY);
    }

    /**
     * 以 JSON encoding=1 发送，便于联调时验证网关的 JSON 分支。
     */
    public MockTransportMessage sendJsonService(int serviceType, JsonNode decoded) throws Exception {
        byte[] serviceData = MAPPER.writeValueAsBytes(decoded);
        return sendRawService(serviceType, serviceData, MockProtocolCodec.ENCODING_JSON);
    }

    public MockTransportMessage sendRawService(int serviceType, byte[] serviceData) throws Exception {
        return sendRawService(serviceType, serviceData, MockProtocolCodec.ENCODING_BINARY);
    }

    /**
     * 直接发送原始 serviceData（0x60 等无 schema 协议、故障注入场景）。
     */
    public MockTransportMessage sendRawService(int serviceType, byte[] serviceData, int encoding)
            throws Exception {
        if (!connected) {
            throw new IOException("not connected");
        }
        byte[] data = serviceData == null ? new byte[0] : serviceData;
        int eventId = eventSequence.incrementAndGet();
        int messageId = messageSequence.incrementAndGet();
        byte[] payload = MockFrameCodec.buildPayload(gatewayId, serviceType, data,
                encoding, eventId, messageId, authToken);
        writeFrame(payload);
        MockTransportMessage sent = sentMessage(serviceType, data, encoding, eventId, messageId, payload);
        System.out.println("[MockGatewayTCP] sent " + codec.hex(serviceType) + " "
                + codec.name(serviceType) + " serviceData=" + data.length
                + " bytes, messageId=" + messageId + ", eventId=" + eventId);
        return sent;
    }

    /**
     * 遍历 schema 中全部协议发送一遍。0x60 没有字段定义，使用原始字节。
     */
    public int sendAllServices() throws Exception {
        int sent = 0;
        for (MockServiceCase testCase : codec.allCases()) {
            if (testCase.isUnsupported()) {
                sendRawService(testCase.getServiceType(), rawSample(), MockProtocolCodec.ENCODING_BINARY);
            } else {
                sendService(testCase.getServiceType(), testCase.getSample());
            }
            sent++;
        }
        return sent;
    }

    public int sendAllServices(List<Integer> serviceTypes) throws Exception {
        int sent = 0;
        for (Integer type : serviceTypes) {
            if (type == null) {
                continue;
            }
            if (codec.protocol(type) != null && codec.protocol(type).path("unsupported").asBoolean()) {
                sendRawService(type, rawSample(), MockProtocolCodec.ENCODING_BINARY);
            } else {
                sendService(type, codec.sample(type));
            }
            sent++;
        }
        return sent;
    }

    private static byte[] rawSample() {
        return new byte[] {0x01, 0x02, 0x03, 0x04, 0x05};
    }

    private MockTransportMessage sentMessage(int serviceType, byte[] serviceData, int encoding,
                                             int eventId, int messageId, byte[] payload) {
        MockTransportMessage message = new MockTransportMessage();
        message.setTransportDataEncoding(2);
        message.setTransportVersion(1);
        message.setTransportDataLength(MockFrameCodec.TRANSPORT_PART_LENGTH + serviceData.length);
        message.setGatewayId(gatewayId);
        message.setNodeId("");
        message.setMessageCreationTime(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date()));
        message.setMessageId(messageId);
        message.setServiceType(serviceType);
        message.setServiceVersion(1);
        message.setServiceDataEncoding(encoding);
        message.setServiceDataProtocolVersion(1);
        message.setServiceDataEncryption(0);
        message.setEventId(eventId);
        message.setServiceData(serviceData);
        message.setFrameLength(payload.length + MockFrameCodec.FRAME_HEADER_SIZE);
        message.setBusiness(codec.decode(serviceType, encoding, 1, 0, serviceData));
        return message;
    }

    /**
     * 兼容旧用法：直接发送已组好的字节（例如手工构造的完整 FF EE 帧）。
     */
    public void sendBytes(byte[] data) throws IOException {
        if (data == null) {
            throw new IllegalArgumentException("data must not be null");
        }
        writeFrameBytes(data);
        System.out.println("[MockGatewayTCP] sent raw bytes=" + data.length);
    }

    private void writeFrame(byte[] payload) throws IOException {
        writeFrameBytes(MockFrameCodec.wrapFrame(payload));
    }

    private void writeFrameBytes(byte[] bytes) throws IOException {
        synchronized (sendLock) {
            OutputStream stream = out;
            if (stream == null || !connected) {
                throw new IOException("not connected");
            }
            stream.write(bytes);
            stream.flush();
        }
    }

    /**
     * 阻塞等待一条下行；超时返回 null。
     */
    public MockTransportMessage awaitMessage(long timeoutMillis) throws InterruptedException {
        return received.poll(timeoutMillis, TimeUnit.MILLISECONDS);
    }

    public List<MockTransportMessage> drainMessages() {
        List<MockTransportMessage> list = new ArrayList<MockTransportMessage>();
        received.drainTo(list);
        return list;
    }

    public long getReceiveCount() {
        return receiveCount.get();
    }

    public BlockingQueue<MockTransportMessage> getReceiveQueue() {
        return received;
    }

    private void printBusiness(MockTransportMessage msg) {
        MockDecodeResult result = msg.getBusiness();
        StringBuilder sb = new StringBuilder();
        int serviceType = msg.getServiceType();
        String name = codec.name(serviceType);
        byte[] downlinkData = msg.getServiceData();
        // serviceType=0 既可能是正常 ACK（serviceData 为空），也可能是认证失败 NAK（首字节为错误码）
        if (serviceType == MockProtocolCodec.SERVICE_ACK
                && downlinkData != null && downlinkData.length > 0) {
            name = "NAK(code=" + (downlinkData[0] & 0xFF) + ")";
        }
        sb.append(System.lineSeparator());
        sb.append("[DOWNLINK] ").append(codec.hex(serviceType))
                .append(" ").append(name)
                .append(" direction=").append(codec.direction(serviceType))
                .append(System.lineSeparator());
        sb.append("  gatewayId=").append(msg.getGatewayId())
                .append(", nodeId=").append(msg.getNodeId())
                .append(", messageId=").append(msg.getMessageId())
                .append(", eventId=").append(msg.getEventId()).append(System.lineSeparator());
        sb.append("  time=").append(msg.getMessageCreationTime())
                .append(", serviceVersion=").append(msg.getServiceVersion())
                .append(", transportEncoding=").append(msg.getTransportDataEncoding())
                .append(", transportVersion=").append(msg.getTransportVersion())
                .append(", frameLength=").append(msg.getFrameLength()).append(System.lineSeparator());
        sb.append("  serviceDataEncoding=").append(msg.getServiceDataEncoding())
                .append(", protocolVersion=").append(msg.getServiceDataProtocolVersion())
                .append(", encryption=").append(msg.getServiceDataEncryption())
                .append(", serviceDataLength=").append(msg.getServiceData().length).append(System.lineSeparator());
        sb.append("  serviceData(hex)=").append(abbreviate(toHex(msg.getServiceData()), 512))
                .append(System.lineSeparator());
        if (result == null) {
            sb.append("  business=null");
        } else {
            sb.append("  business=").append(result.getStatus());
            if (result.getError() != null) {
                sb.append(" (").append(result.getError()).append(")");
            }
            if (result.getBusiness() != null) {
                try {
                    sb.append(System.lineSeparator())
                            .append(MAPPER.writerWithDefaultPrettyPrinter()
                                    .writeValueAsString(result.getBusiness()));
                } catch (Exception e) {
                    sb.append(" [").append(result.getBusiness().toString()).append("]");
                }
            }
        }
        System.out.println(sb.toString());
    }

    private static String abbreviate(String text, int max) {
        if (text == null) {
            return "null";
        }
        return text.length() <= max ? text : text.substring(0, max) + "...(" + text.length() + " chars)";
    }

    private static String toHex(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return "";
        }
        char[] hex = "0123456789abcdef".toCharArray();
        char[] out = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int v = bytes[i] & 0xFF;
            out[i * 2] = hex[v >>> 4];
            out[i * 2 + 1] = hex[v & 0x0F];
        }
        return new String(out);
    }

    @Override
    public void close() {
        boolean wasConnected = connected;
        connected = false;
        Socket s = socket;
        if (s != null) {
            try {
                s.close();
            } catch (IOException ignored) {
                // ignore
            }
        }
        Thread t = receiveThread;
        if (t != null && t != Thread.currentThread()) {
            t.interrupt();
            try {
                t.join(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        if (wasConnected) {
            System.out.println("[MockGatewayTCP] closed");
        }
    }

    // ===================== CLI =====================

    public static void main(String[] args) {
        String host = "127.0.0.1";
        int port = DEFAULT_PORT;
        boolean all = false;
        boolean testMode = false;
        boolean live = false;
        boolean listenSpecified = false;
        int listenSeconds = DEFAULT_LISTEN_SECONDS;
        String gatewayId = DEFAULT_GATEWAY_ID;
        String json = null;
        String authSecret = null;
        String tokenHex = null;
        List<Integer> types = new ArrayList<Integer>();
        List<String> positional = new ArrayList<String>();

        try {
            for (int i = 0; i < args.length; i++) {
                String arg = args[i];
                if ("--help".equals(arg) || "-h".equals(arg)) {
                    printUsage();
                    return;
                }
                if ("--test".equals(arg)) {
                    testMode = true;
                } else if ("--live".equals(arg)) {
                    live = true;
                } else if ("--all".equals(arg)) {
                    all = true;
                } else if (arg.startsWith("--type=")) {
                    types.add(Integer.decode(arg.substring("--type=".length())));
                } else if ("--type".equals(arg) && i + 1 < args.length) {
                    types.add(Integer.decode(args[++i]));
                } else if (arg.startsWith("--json=")) {
                    json = arg.substring("--json=".length());
                } else if ("--json".equals(arg) && i + 1 < args.length) {
                    json = args[++i];
                } else if (arg.startsWith("--listen=")) {
                    listenSeconds = Integer.parseInt(arg.substring("--listen=".length()));
                    listenSpecified = true;
                } else if ("--listen".equals(arg) && i + 1 < args.length) {
                    listenSeconds = Integer.parseInt(args[++i]);
                    listenSpecified = true;
                } else if (arg.startsWith("--gateway-id=")) {
                    gatewayId = arg.substring("--gateway-id=".length());
                } else if ("--gateway-id".equals(arg) && i + 1 < args.length) {
                    gatewayId = args[++i];
                } else if (arg.startsWith("--auth-secret=")) {
                    authSecret = arg.substring("--auth-secret=".length());
                } else if ("--auth-secret".equals(arg) && i + 1 < args.length) {
                    authSecret = args[++i];
                } else if (arg.startsWith("--token=")) {
                    tokenHex = arg.substring("--token=".length());
                } else if ("--token".equals(arg) && i + 1 < args.length) {
                    tokenHex = args[++i];
                } else if (arg.startsWith("--")) {
                    throw new IllegalArgumentException("unknown option: " + arg);
                } else {
                    positional.add(arg);
                }
            }
            if (positional.size() > 0) {
                host = positional.get(0);
            }
            if (positional.size() > 1) {
                port = Integer.parseInt(positional.get(1));
            }
        } catch (RuntimeException e) {
            System.err.println("argument error: " + e.getMessage());
            printUsage();
            return;
        }

        // 无参数（或 --test）默认执行完整测试套件，避免只发一条示例报文就退出。
        boolean explicitLive = live || !positional.isEmpty() || all
                || !types.isEmpty() || json != null || listenSpecified
                || authSecret != null || tokenHex != null;
        if (testMode || !explicitLive) {
            runBuiltInTests();
            return;
        }
        if (live && types.isEmpty()) {
            all = true;
        }

        MockGatewayTCP client = new MockGatewayTCP();
        client.setGatewayId(gatewayId);
        int sent = 0;
        try {
            client.connect(host, port);
            if (tokenHex != null && !tokenHex.trim().isEmpty()) {
                client.setAuthToken(parseGatewayToken(tokenHex));
                System.out.println("[MockGatewayTCP] using explicit token(hex)="
                        + toHex(client.getAuthToken()));
            } else if (authSecret != null && !authSecret.isEmpty()) {
                if (!client.authenticate(authSecret, RECEIVE_TIMEOUT_MS)) {
                    throw new IllegalStateException("gateway authentication failed; "
                            + "check --auth-secret and gateway registration");
                }
            } else {
                System.err.println("[MockGatewayTCP] WARNING: no --auth-secret/--token supplied; "
                        + "uplink will be rejected with NAK unless master-token is enabled");
            }
            if (all) {
                sent = client.sendAllServices();
                System.out.println("[MockGatewayTCP] sent all " + sent + " service types");
            } else if (!types.isEmpty()) {
                JsonNode custom = null;
                if (json != null) {
                    custom = MAPPER.readTree(json);
                }
                for (Integer type : types) {
                    if (custom != null && custom.isObject()) {
                        client.sendService(type, custom);
                    } else if (codecUnsupported(type)) {
                        client.sendRawService(type, rawSample());
                    } else {
                        client.sendService(type, client.getCodec().sample(type));
                    }
                    sent++;
                }
            } else {
                client.sendService(101, client.getCodec().sample(101));
                sent = 1;
            }

            long deadline = System.currentTimeMillis() + Math.max(listenSeconds, 0) * 1000L;
            List<MockTransportMessage> receivedMessages = new ArrayList<MockTransportMessage>();
            while (System.currentTimeMillis() < deadline) {
                long remain = deadline - System.currentTimeMillis();
                MockTransportMessage message = client.awaitMessage(Math.max(1L, Math.min(remain, 500L)));
                if (message != null) {
                    receivedMessages.add(message);
                }
            }
            printLiveSummary(sent, receivedMessages);
        } catch (Exception e) {
            System.err.println("[MockGatewayTCP] failed: " + e.getMessage());
            e.printStackTrace(System.err);
        } finally {
            client.close();
        }
    }

    /**
     * 内置完整测试套件：38 协议编解码 + schema 同步 + 真实 Netty 38 类上下行闭环。
     * 不依赖外部 ProxyTcp / RabbitMQ / DB。
     *
     * <p>迁移说明：JUnit 4 移除后 JUnitCore/RunListener 不可用，
     * 改用 JUnit Platform Launcher API 运行内置测试。
     */
    private static void runBuiltInTests() {
        System.out.println("[MockGatewayTCP] no live args: running built-in full test suite ("
                + BUILTIN_TEST_CLASSES.length + " test classes)");
        LauncherDiscoveryRequestBuilder builder = LauncherDiscoveryRequestBuilder.request();
        for (Class<?> testClass : BUILTIN_TEST_CLASSES) {
            builder.selectors(selectClass(testClass));
        }
        SummaryGeneratingListener listener = new SummaryGeneratingListener() {
            @Override
            public void executionFinished(TestIdentifier identifier, TestExecutionResult result) {
                super.executionFinished(identifier, result);
                if (identifier.isTest()) {
                    if (result.getStatus() == TestExecutionResult.Status.SUCCESSFUL) {
                        System.out.println("[TEST PASS] " + identifier.getDisplayName());
                    } else if (result.getStatus() == TestExecutionResult.Status.FAILED) {
                        Throwable throwable = result.getThrowable().orElse(null);
                        System.err.println("[TEST FAIL] " + identifier.getDisplayName()
                                + ": " + (throwable == null ? "" : throwable.getMessage()));
                    }
                }
            }
        };
        LauncherFactory.create().execute(builder.build(), listener);
        TestExecutionSummary summary = listener.getSummary();
        long run = summary.getTestsSucceededCount() + summary.getTestsFailedCount()
                + summary.getTestsSkippedCount() + summary.getTestsAbortedCount();
        System.out.println("[MockGatewayTCP] built-in tests: run=" + run
                + " failures=" + summary.getTestsFailedCount()
                + " skipped=" + summary.getTestsSkippedCount()
                + " aborted=" + summary.getTestsAbortedCount()
                + " time=" + summary.getTimeFinished() + "ms"
                + " => " + (summary.getTotalFailureCount() == 0 ? "PASS" : "FAIL"));
        if (summary.getTotalFailureCount() > 0) {
            summary.printFailuresTo(new java.io.PrintWriter(System.err));
            System.exit(1);
        }
    }

    private static void printLiveSummary(int sent, List<MockTransportMessage> messages) {
        Map<Integer, Integer> byType = new TreeMap<Integer, Integer>();
        int ok = 0;
        int empty = 0;
        int unsupported = 0;
        int failed = 0;
        int ack = 0;
        for (MockTransportMessage message : messages) {
            int type = message.getServiceType();
            Integer count = byType.get(type);
            byType.put(type, count == null ? 1 : count + 1);
            if (type == MockProtocolCodec.SERVICE_ACK) {
                ack++;
            }
            MockDecodeResult business = message.getBusiness();
            if (business == null) {
                failed++;
            } else {
                switch (business.getStatus()) {
                    case OK:
                        ok++;
                        break;
                    case EMPTY:
                        empty++;
                        break;
                    case UNSUPPORTED:
                        unsupported++;
                        break;
                    case FAILED:
                    default:
                        failed++;
                        break;
                }
            }
        }
        StringBuilder types = new StringBuilder();
        for (Map.Entry<Integer, Integer> entry : byType.entrySet()) {
            if (types.length() > 0) {
                types.append(", ");
            }
            types.append(hexType(entry.getKey())).append(" x").append(entry.getValue());
        }
        System.out.println("[MockGatewayTCP] SUMMARY sent=" + sent
                + " received=" + messages.size()
                + " ack=" + ack
                + " businessOK=" + ok
                + " businessEMPTY=" + empty
                + " businessUNSUPPORTED=" + unsupported
                + " businessFAILED=" + failed);
        System.out.println("[MockGatewayTCP] downlink by serviceType: "
                + (types.length() == 0 ? "none" : types.toString()));
        System.out.println("[MockGatewayTCP] note: 0x00 SERVICE_ACK is ProxyTcp's uplink ack; "
                + "call platform_java POST /api/gateways/{id}/downlink to receive business downlinks");
    }

    private static String hexType(int serviceType) {
        return String.format("0x%02X", serviceType);
    }

    private static boolean codecUnsupported(int serviceType) {
        return serviceType == 96;
    }

    private static void printUsage() {
        System.out.println("Usage:");
        System.out.println("  MockGatewayTCP                       run built-in full test suite (default)");
        System.out.println("  MockGatewayTCP --test                same as above");
        System.out.println("  MockGatewayTCP --live [host] [port]  connect a real ProxyTcp, send all 38 types");
        System.out.println("  MockGatewayTCP [host] [port] [options]  live gateway simulation");
        System.out.println("Options (live mode):");
        System.out.println("  --all                 send all 38 service types with schema samples");
        System.out.println("  --type=<code>          send one service type (decimal or 0xHEX), repeatable");
        System.out.println("  --json=<jsonObject>    use custom decoded JSON for --type");
        System.out.println("  --listen=<seconds>     keep receiving downlinks after sending (default "
                + DEFAULT_LISTEN_SECONDS + ")");
        System.out.println("  --gateway-id=<id>       override simulated gatewayId (default "
                + DEFAULT_GATEWAY_ID + ")");
        System.out.println("  --auth-secret=<secret> send 0x69 auth request, use returned token for uplink");
        System.out.println("  --token=<hex|ascii>    explicit 4-byte token (8 hex chars or 4 ASCII chars)");
        System.out.println("Examples:");
        System.out.println("  MockGatewayTCP                                   # 38-type codec + Netty closed-loop tests");
        System.out.println("  MockGatewayTCP --live --listen=30                 # all 38 types to 127.0.0.1:50001");
        System.out.println("  MockGatewayTCP 127.0.0.1 50001 --type=101 --listen=15");
        System.out.println("  MockGatewayTCP 127.0.0.1 50001 --all --listen=30");
        System.out.println("  MockGatewayTCP 127.0.0.1 50001 --type=101 --json={\"appType\":1,\"action\":9}");
        System.out.println("  MockGatewayTCP 127.0.0.1 50001 --type=0x18 --auth-secret=<secret> --listen=20");
    }
}
