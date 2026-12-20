package com.iot.messagemanager.channel;

import lombok.Data;

/** 渠道发送结果。 */
@Data
public class ChannelSendResult {
    private boolean success;
    private String providerMsgId;
    private String failReason;

    public static ChannelSendResult ok(String providerMsgId) {
        ChannelSendResult r = new ChannelSendResult();
        r.success = true;
        r.providerMsgId = providerMsgId;
        return r;
    }

    public static ChannelSendResult fail(String reason) {
        ChannelSendResult r = new ChannelSendResult();
        r.success = false;
        r.failReason = reason;
        return r;
    }
}
