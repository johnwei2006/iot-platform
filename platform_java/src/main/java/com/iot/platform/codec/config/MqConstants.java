package com.iot.platform.codec.config;

/**
 * RabbitMQ 队列/交换器命名常量。
 * 合并 dtm 后平台只保留与 ProxyTcp 直接交互的两条路由：proxy.uplink（上行入口）、proxy.downlink（下行出口）。
 */
public final class MqConstants {

    public static final String EXCHANGE = "iot.exchange";
    public static final String DLX = "iot.dlx";
    public static final String DLQ = "iot.dlq";

    /** 网关（ProxyTcp）上行入口：平台直接从此消费并在进程内解码 */
    public static final String PROXY_UPLINK = "proxy.uplink";
    /** 网关下行入口：平台进程内编码后直接发布到此，由 ProxyTcp 消费 */
    public static final String PROXY_DOWNLINK = "proxy.downlink";

    /** 第三方厂商上行入口（third_party -> 平台）：统一走平台上行处理管线 */
    public static final String THIRD_UPLINK = "third.uplink";
    /** 第三方厂商下行出口（平台 -> third_party）：控制指令路由到厂商适配器 */
    public static final String THIRD_DOWNLINK = "third.downlink";

    private MqConstants() {
    }
}
