package com.iot.api.message;

/** 通知渠道编码。新增渠道只加枚举值并实现对应 MessageChannel Bean。 */
public enum ChannelCode {
    WEB,
    MINI_APP,
    WECHAT_MP,
    DINGTALK,
    SMS,
    PHONE
}
