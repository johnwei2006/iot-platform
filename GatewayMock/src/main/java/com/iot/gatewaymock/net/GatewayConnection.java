package com.iot.gatewaymock.net;

import java.io.IOException;
import java.util.function.Consumer;

import com.iot.gatewaymock.model.TransportMessage;

/** TCP 连接的抽象，便于认证/下行处理器做无网络单测。 */
public interface GatewayConnection extends AutoCloseable {

    void connect() throws IOException;

    boolean isConnected();

    /** 发送一个完整 payload（本方法负责加 FF EE 帧头）。 */
    void send(byte[] payload) throws IOException;

    void addListener(Consumer<TransportMessage> listener);

    void removeListener(Consumer<TransportMessage> listener);

    void setLinkListener(Runnable onBroken);

    @Override
    void close();
}
