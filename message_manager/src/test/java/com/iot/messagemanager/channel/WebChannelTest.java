package com.iot.messagemanager.channel;

import com.iot.messagemanager.mapper.SysMessageMapper;
import com.iot.messagemanager.model.MsgMessage;
import com.iot.messagemanager.model.MsgReceiver;
import com.iot.messagemanager.model.SysMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WebChannelTest {

    @Mock
    private SysMessageMapper sysMessageMapper;

    @InjectMocks
    private WebChannel channel;

    @Test
    void reusesExistingAlarmRowInsteadOfDuplicatingInbox() {
        MsgMessage message = new MsgMessage();
        message.setBizType("ALARM");
        message.setBizId("alarm-1");
        message.setTitle("指标超限告警");
        MsgReceiver receiver = new MsgReceiver();
        receiver.setUserId("user-1");
        DeliveryContext context = new DeliveryContext();
        context.setMessage(message);
        context.setReceiver(receiver);
        context.setContent("temp 超限");

        SysMessage existing = new SysMessage();
        existing.setId("inbox-1");
        when(sysMessageMapper.findAlarmByRefAndUser("alarm-1", "user-1")).thenReturn(existing);

        ChannelSendResult result = channel.send(context);

        assertTrue(result.isSuccess());
        assertEquals("inbox-1", result.getProviderMsgId());
        verify(sysMessageMapper, never()).insert(any(SysMessage.class));
    }
}
