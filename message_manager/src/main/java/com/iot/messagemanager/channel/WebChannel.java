package com.iot.messagemanager.channel;

import com.iot.messagemanager.mapper.SysMessageMapper;
import com.iot.messagemanager.model.SysMessage;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.UUID;

/** Web 站内信渠道：写入 sys_message，阅读回执同步更新该表。 */
@Component
public class WebChannel implements MessageChannel {

    private final SysMessageMapper sysMessageMapper;

    public WebChannel(SysMessageMapper sysMessageMapper) {
        this.sysMessageMapper = sysMessageMapper;
    }

    @Override
    public String code() {
        return "WEB";
    }

    @Override
    public ChannelSendResult send(DeliveryContext context) {
        String userId = context.getReceiver().getUserId();
        if (userId == null || userId.isBlank()) {
            return ChannelSendResult.fail("WEB 渠道需要 userId");
        }
        String bizType = context.getMessage().getBizType();
        String type = bizType == null || bizType.length() > 16 ? "SYSTEM" : bizType;
        if ("ALARM".equals(type) && context.getMessage().getBizId() != null) {
            SysMessage existing = sysMessageMapper.findAlarmByRefAndUser(
                    context.getMessage().getBizId(), userId);
            if (existing != null) {
                return ChannelSendResult.ok(existing.getId());
            }
        }
        SysMessage message = new SysMessage();
        message.setId(UUID.randomUUID().toString());
        message.setUserId(userId);
        message.setType(type);
        message.setRefId(context.getMessage().getBizId());
        message.setTitle(context.getMessage().getTitle());
        message.setContent(context.getContent());
        message.setCreatedAt(LocalDateTime.now());
        sysMessageMapper.insert(message);
        return ChannelSendResult.ok(message.getId());
    }
}
