package com.iot.gatewaymock.net;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.iot.gatewaymock.codec.GatewayFrameCodec;
import com.iot.gatewaymock.codec.ProtocolCodec;
import com.iot.gatewaymock.config.GatewayConfig;
import com.iot.gatewaymock.model.TransportMessage;

/** 单 Socket + 独立接收线程的网关 TCP 客户端；接收线程为守护线程，不阻塞 JVM 退出。 */
public final class GatewayTcpClient implements GatewayConnection {

    private static final Logger log = LoggerFactory.getLogger(GatewayTcpClient.class);

    private final GatewayConfig config;
    private final ProtocolCodec codec;
    private final List<Consumer<TransportMessage>> listeners = new CopyOnWriteArrayList<>();
    private final AtomicLong receiveCount = new AtomicLong();
    private final AtomicLong sentCount = new AtomicLong();
    private final Object sendLock = new Object();

    private volatile Socket socket;
    private volatile InputStream in;
    private volatile OutputStream out;
    private volatile Thread receiveThread;
    private volatile boolean running;
    private volatile Runnable linkListener = () -> { };

    public GatewayTcpClient(GatewayConfig config, ProtocolCodec codec) {
        this.config = config;
        this.codec = codec;
    }

    @Override
    public void connect() throws IOException {
        if (running) {
            return;
        }
        Socket newSocket = new Socket();
        newSocket.connect(new InetSocketAddress(config.getHost(), config.getPort()),
                config.getConnectTimeoutMs());
        newSocket.setTcpNoDelay(true);
        this.socket = newSocket;
        this.in = newSocket.getInputStream();
        this.out = newSocket.getOutputStream();
        this.running = true;
        this.receiveThread = new Thread(this::receiveLoop, "gateway-mock-rx");
        this.receiveThread.setDaemon(true);
        this.receiveThread.start();
        log.info("connected to {}:{}", config.getHost(), config.getPort());
    }

    @Override
    public boolean isConnected() {
        return running && socket != null && socket.isConnected() && !socket.isClosed();
    }

    @Override
    public void send(byte[] payload) throws IOException {
        if (!isConnected()) {
            throw new IOException("not connected");
        }
        byte[] frame = GatewayFrameCodec.wrapFrame(payload);
        synchronized (sendLock) {
            out.write(frame);
            out.flush();
        }
        sentCount.incrementAndGet();
    }

    @Override
    public void addListener(Consumer<TransportMessage> listener) {
        listeners.add(listener);
    }

    @Override
    public void removeListener(Consumer<TransportMessage> listener) {
        listeners.remove(listener);
    }

    @Override
    public void setLinkListener(Runnable onBroken) {
        this.linkListener = onBroken == null ? () -> { } : onBroken;
    }

    public long getReceiveCount() {
        return receiveCount.get();
    }

    public long getSentCount() {
        return sentCount.get();
    }

    private void receiveLoop() {
        try {
            while (running) {
                byte[] payload = GatewayFrameCodec.readFrame(in);
                if (payload == null) {
                    break;
                }
                receiveCount.incrementAndGet();
                TransportMessage message;
                try {
                    message = GatewayFrameCodec.decodePayload(payload, codec);
                } catch (Exception e) {
                    log.warn("drop invalid frame: {}", e.getMessage());
                    continue;
                }
                for (Consumer<TransportMessage> listener : listeners) {
                    try {
                        listener.accept(message);
                    } catch (Exception e) {
                        log.warn("downlink listener failed: {}", e.getMessage());
                    }
                }
            }
        } catch (IOException e) {
            if (running) {
                log.warn("connection broken: {}", e.getMessage());
            }
        } finally {
            boolean wasRunning = running;
            running = false;
            closeQuietly(socket);
            if (wasRunning) {
                linkListener.run();
            }
        }
    }

    @Override
    public void close() {
        running = false;
        closeQuietly(socket);
        Thread rx = receiveThread;
        if (rx != null) {
            rx.interrupt();
        }
    }

    private static void closeQuietly(Socket s) {
        if (s != null) {
            try {
                s.close();
            } catch (IOException ignored) {
                // ignore
            }
        }
    }
}
