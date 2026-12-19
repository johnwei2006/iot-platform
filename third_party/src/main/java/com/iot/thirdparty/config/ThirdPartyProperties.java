package com.iot.thirdparty.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** thirdparty.* 服务参数（见 DESIGN.md §12）。 */
@Component
@ConfigurationProperties(prefix = "thirdparty")
public class ThirdPartyProperties {

    private Mq mq = new Mq();
    /** AES-256-GCM 主密钥（环境变量 THIRD_PARTY_CRYPTO_KEY 注入，必填） */
    private String cryptoKey = "";
    private Mqtt mqtt = new Mqtt();
    private long heartbeatIntervalSeconds = 60;
    /** REST PULL 轮询间隔秒 */
    private long pullIntervalSeconds = 60;
    /** 连续拉取失败达到该次数时网关置 OFFLINE */
    private int pollFailureThreshold = 3;
    /** POLL_STATUS 反馈对账间隔秒 */
    private long controlPollIntervalSeconds = 5;

    public static class Mq {
        private String exchange = "iot.exchange";
        private String uplinkRoutingKey = "third.uplink";
        private String downlinkQueue = "third.downlink";

        public String getExchange() { return exchange; }
        public void setExchange(String exchange) { this.exchange = exchange; }
        public String getUplinkRoutingKey() { return uplinkRoutingKey; }
        public void setUplinkRoutingKey(String uplinkRoutingKey) { this.uplinkRoutingKey = uplinkRoutingKey; }
        public String getDownlinkQueue() { return downlinkQueue; }
        public void setDownlinkQueue(String downlinkQueue) { this.downlinkQueue = downlinkQueue; }
    }

    public static class Mqtt {
        /** 断线重连延迟秒（Paho automaticReconnect 底层间隔由其自身控制，此处作为重试兜底） */
        private int reconnectDelaySeconds = 10;

        public int getReconnectDelaySeconds() { return reconnectDelaySeconds; }
        public void setReconnectDelaySeconds(int reconnectDelaySeconds) { this.reconnectDelaySeconds = reconnectDelaySeconds; }
    }

    public Mq getMq() { return mq; }
    public void setMq(Mq mq) { this.mq = mq; }
    public String getCryptoKey() { return cryptoKey; }
    public void setCryptoKey(String cryptoKey) { this.cryptoKey = cryptoKey; }
    public Mqtt getMqtt() { return mqtt; }
    public void setMqtt(Mqtt mqtt) { this.mqtt = mqtt; }
    public long getHeartbeatIntervalSeconds() { return heartbeatIntervalSeconds; }
    public void setHeartbeatIntervalSeconds(long heartbeatIntervalSeconds) { this.heartbeatIntervalSeconds = heartbeatIntervalSeconds; }
    public long getPullIntervalSeconds() { return pullIntervalSeconds; }
    public void setPullIntervalSeconds(long pullIntervalSeconds) { this.pullIntervalSeconds = pullIntervalSeconds; }
    public int getPollFailureThreshold() { return pollFailureThreshold; }
    public void setPollFailureThreshold(int pollFailureThreshold) { this.pollFailureThreshold = pollFailureThreshold; }
    public long getControlPollIntervalSeconds() { return controlPollIntervalSeconds; }
    public void setControlPollIntervalSeconds(long controlPollIntervalSeconds) {
        this.controlPollIntervalSeconds = controlPollIntervalSeconds;
    }
}
