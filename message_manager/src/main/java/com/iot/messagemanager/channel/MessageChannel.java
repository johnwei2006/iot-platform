package com.iot.messagemanager.channel;

/** 通知渠道 SPI。新增渠道只需实现此接口并注册为 Spring Bean。 */
public interface MessageChannel {

    /** 对应 ChannelCode 名称，如 WEB / DINGTALK。 */
    String code();

    ChannelSendResult send(DeliveryContext context);
}
