package com.iot.gatewaymock.net;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import com.iot.gatewaymock.model.TransportMessage;

/** 无 Socket 的连接桩：记录发出的 payload，可注入回调模拟服务端响应。 */
final class FakeConnection implements GatewayConnection {

    final List<byte[]> sent = new ArrayList<>();
    final List<Consumer<TransportMessage>> listeners = new ArrayList<>();
    Consumer<byte[]> sendHook = payload -> { };
    Runnable brokenListener = () -> { };
    private boolean connected;

    @Override public void connect() { connected = true; }
    @Override public boolean isConnected() { return connected; }

    @Override
    public void send(byte[] payload) throws IOException {
        sent.add(payload.clone());
        sendHook.accept(payload);
    }

    @Override public void addListener(Consumer<TransportMessage> listener) { listeners.add(listener); }
    @Override public void removeListener(Consumer<TransportMessage> listener) { listeners.remove(listener); }
    @Override public void setLinkListener(Runnable onBroken) { brokenListener = onBroken; }
    @Override public void close() { connected = false; }

    void deliver(TransportMessage message) {
        for (Consumer<TransportMessage> listener : new ArrayList<>(listeners)) {
            listener.accept(message);
        }
    }
}
