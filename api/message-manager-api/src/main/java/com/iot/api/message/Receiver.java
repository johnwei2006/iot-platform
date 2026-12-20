package com.iot.api.message;

import lombok.Data;

import java.util.List;

/**
 * 接收人。userId 与直接标识可混用：传 userId 时由消息管理解析联系方式；
 * 直接传 openid / phone / dingTalkUserId 时跳过解析。
 */
@Data
public class Receiver {
    private String userId;
    private String openid;
    private String phone;
    private String dingTalkUserId;
    /** 仅对该接收人生效的渠道覆盖；为空时使用消息级 channels。 */
    private List<String> channels;
}
