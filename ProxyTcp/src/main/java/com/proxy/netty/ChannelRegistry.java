package com.proxy.netty;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

import io.netty.channel.Channel;

/**
 * Netty 接入层的会话注册表（ProxyTcp 唯一 TCP 接入层使用）。
 *
 * <ul>
 *   <li>addressChannels: "ip:port" -> Channel，连接建立时注册、关闭时移除；</li>
 *   <li>gatewayChannels: gatewayId -> Channel，上行解码得到 gatewayId 后由
 *       TransportUplinkProcessor 调用 bindGateway 绑定，供下行按 gatewayId 取 Channel 写回。</li>
 * </ul>
 */
@Component
public class ChannelRegistry {

    private final Map<String, Channel> addressChannels = new ConcurrentHashMap<>();
    private final Map<String, Channel> gatewayChannels = new ConcurrentHashMap<>();

    public void registerAddress(String addressKey, Channel channel) {
        addressChannels.put(addressKey, channel);
    }

    public void unregisterAddress(String addressKey) {
        addressChannels.remove(addressKey);
    }

    public void bindGateway(String gatewayId, String ip, int port) {
        Channel channel = addressChannels.get(ip + ":" + port);
        if (channel != null) {
            gatewayChannels.put(gatewayId, channel);
        }
    }

    public Channel getChannel(String gatewayId) {
        return gatewayChannels.get(gatewayId);
    }

    public void unregisterGateway(String gatewayId) {
        gatewayChannels.remove(gatewayId);
    }

    /** 仅当该 gatewayId 仍绑定在这次关闭的 Channel 上时才移除，避免误删重连后的新绑定。 */
    public void unregisterGatewayByChannel(Channel channel) {
        if (channel == null) {
            return;
        }
        gatewayChannels.entrySet().removeIf(entry -> entry.getValue() == channel);
    }

    /** 当前是否真的有活跃 TCP Channel：比持久化 GatewayInfo.status 更实时。 */
    public boolean isGatewayOnline(String gatewayId) {
        Channel channel = gatewayChannels.get(gatewayId);
        return channel != null && channel.isActive();
    }

    /**
     * 当前在线的设备 gatewayId 集合（即已绑定 Channel 的设备），供重发调度判断设备是否在线。
     */
    public java.util.Set<String> getOnlineGatewayIds() {
        return gatewayChannels.keySet();
    }
}
