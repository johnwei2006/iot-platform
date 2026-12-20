package com.iot.messagemanager;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.api.message.MessageVO;
import com.iot.api.message.Receiver;
import com.iot.api.message.SendMessageRequest;
import com.iot.messagemanager.channel.WebChannel;
import com.iot.messagemanager.mapper.MsgDeliveryMapper;
import com.iot.messagemanager.mapper.MsgMessageEventMapper;
import com.iot.messagemanager.mapper.MsgMessageMapper;
import com.iot.messagemanager.mapper.MsgReceiverMapper;
import com.iot.messagemanager.mapper.MsgTemplateMapper;
import com.iot.messagemanager.mapper.SysMessageMapper;
import com.iot.messagemanager.mapper.SysUserRefMapper;
import com.iot.messagemanager.model.MsgDelivery;
import com.iot.messagemanager.model.MsgMessage;
import com.iot.messagemanager.model.MsgReceiver;
import com.iot.messagemanager.model.SysMessage;
import com.iot.messagemanager.service.MessageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MessageServiceTest {

    @Mock private MsgMessageMapper messageMapper;
    @Mock private MsgReceiverMapper receiverMapper;
    @Mock private MsgDeliveryMapper deliveryMapper;
    @Mock private MsgTemplateMapper templateMapper;
    @Mock private MsgMessageEventMapper eventMapper;
    @Mock private SysMessageMapper sysMessageMapper;
    @Mock private SysUserRefMapper sysUserRefMapper;

    private MessageService service;

    @BeforeEach
    void setUp() {
        WebChannel webChannel = new WebChannel(sysMessageMapper);
        service = new MessageService(messageMapper, receiverMapper, deliveryMapper, templateMapper,
                eventMapper, sysMessageMapper, sysUserRefMapper, new ObjectMapper(), List.of(webChannel));
        ReflectionTestUtils.setField(service, "maxAttempts", 3);
        ReflectionTestUtils.setField(service, "batchSize", 100);
        ReflectionTestUtils.setField(service, "staleSendingMinutes", 10);
    }

    private SendMessageRequest request() {
        SendMessageRequest req = new SendMessageRequest();
        req.setProductCode("IOT");
        req.setBizType("ALARM");
        req.setBizId("alarm-1");
        req.setTitle("温度超限");
        req.setContent("38.5℃");
        req.setChannels(List.of("WEB"));
        req.setTemplateParams(Map.of("level", "3"));
        Receiver receiver = new Receiver();
        receiver.setUserId("user-1");
        req.setReceivers(List.of(receiver));
        req.setIdempotencyKey("IOT:ALARM:alarm-1");
        return req;
    }

    @Test
    @SuppressWarnings("unchecked")
    void createDispatchesWebChannelImmediately() {
        List<MsgDelivery> inserted = new ArrayList<>();
        List<MsgMessage> insertedMessages = new ArrayList<>();
        when(messageMapper.selectOne(any())).thenReturn(null);
        when(messageMapper.selectById(any())).thenAnswer(i ->
                insertedMessages.isEmpty() ? null : insertedMessages.get(0));
        when(sysUserRefMapper.findById("user-1")).thenReturn(null);
        MsgReceiver receiver = new MsgReceiver();
        receiver.setUserId("user-1");
        when(receiverMapper.selectById(any())).thenReturn(receiver);
        doAnswer(invocation -> {
            insertedMessages.add(invocation.getArgument(0));
            return null;
        }).when(messageMapper).insert(any(MsgMessage.class));
        doAnswer(invocation -> {
            inserted.add(invocation.getArgument(0));
            return null;
        }).when(deliveryMapper).insert(any(MsgDelivery.class));
        when(deliveryMapper.selectList(any())).thenAnswer(invocation -> new ArrayList<>(inserted));
        when(deliveryMapper.update(any(), any())).thenReturn(1);
        when(messageMapper.update(any(), any())).thenReturn(1);

        MessageVO vo = service.create(request(), "tester", "ORG");

        assertNotNull(vo.getMessageId());
        verify(sysMessageMapper).insert(any(SysMessage.class));
        assertEquals("SENT", vo.getStatus());
    }

    @Test
    @SuppressWarnings("unchecked")
    void duplicateIdempotencyKeyReturnsExistingMessage() {
        MsgMessage existing = new MsgMessage();
        existing.setId("existing-id");
        existing.setStatus("SENT");
        existing.setProductCode("IOT");
        existing.setBizType("ALARM");
        existing.setBizId("alarm-1");
        when(messageMapper.selectOne(any())).thenReturn(existing);
        when(deliveryMapper.selectList(any())).thenReturn(List.of());

        MessageVO vo = service.create(request(), "tester", "ORG");

        assertEquals("existing-id", vo.getMessageId());
        verify(messageMapper, never()).insert(any(MsgMessage.class));
        verify(sysMessageMapper, never()).insert(any(SysMessage.class));
    }

    private MsgMessage message(String id, String orgCode) {
        MsgMessage message = new MsgMessage();
        message.setId(id);
        message.setProductCode("IOT");
        message.setBizType("ALARM");
        message.setBizId(id);
        message.setOrgCode(orgCode);
        message.setStatus("SENT");
        message.setTitle("告警");
        message.setContent("内容");
        return message;
    }

    private MsgReceiver receiver(String messageId, String userId) {
        MsgReceiver receiver = new MsgReceiver();
        receiver.setId(messageId + "-" + userId);
        receiver.setMessageId(messageId);
        receiver.setUserId(userId);
        return receiver;
    }

    @Test
    @SuppressWarnings("unchecked")
    void listFiltersByOrgWhenNoUserReceiver() {
        when(messageMapper.selectList(any())).thenReturn(List.of(message("m1", "ORG1"), message("m2", "ORG2")));
        when(receiverMapper.selectList(any())).thenReturn(List.of());
        when(deliveryMapper.selectList(any())).thenReturn(List.<MsgDelivery>of());

        List<MessageVO> result = service.list(null, null, null, null, "ORG1", "user-1", false);

        assertEquals(1, result.size());
        assertEquals("m1", result.get(0).getMessageId());
    }

    @Test
    @SuppressWarnings("unchecked")
    void listOnlyShowsSpecifiedReceiverToThatUser() {
        when(messageMapper.selectList(any())).thenReturn(List.of(message("m1", "ORG1"), message("m2", "ORG1")));
        when(receiverMapper.selectList(any())).thenReturn(List.of(
                receiver("m1", "user-1"), receiver("m2", "user-2")));
        when(deliveryMapper.selectList(any())).thenReturn(List.<MsgDelivery>of());

        List<MessageVO> result = service.list(null, null, null, null, "ORG1", "user-1", false);

        assertEquals(1, result.size());
        assertEquals("m1", result.get(0).getMessageId());
    }

    @Test
    @SuppressWarnings("unchecked")
    void superAdminListIgnoresOrgAndReceiverScope() {
        when(messageMapper.selectList(any())).thenReturn(List.of(message("m1", "ORG1"), message("m2", "ORG2")));
        when(deliveryMapper.selectList(any())).thenReturn(List.<MsgDelivery>of());

        List<MessageVO> result = service.list(null, null, null, null, "ORG1", "user-9", true);

        assertEquals(2, result.size());
    }

    @Test
    @SuppressWarnings("unchecked")
    void getRejectsMessageOfAnotherReceiver() {
        when(messageMapper.selectById("m1")).thenReturn(message("m1", "ORG1"));
        when(receiverMapper.selectList(any())).thenReturn(List.of(receiver("m1", "user-2")));

        assertThrows(ResponseStatusException.class,
                () -> service.get("m1", "user-1", "ORG1", false));
    }

    @Test
    @SuppressWarnings("unchecked")
    void markReadRejectsDeliveryOfAnotherReceiver() {
        MsgDelivery delivery = new MsgDelivery();
        delivery.setId("d1");
        delivery.setMessageId("m1");
        delivery.setReceiverId("r1");
        when(deliveryMapper.selectById("d1")).thenReturn(delivery);
        when(messageMapper.selectById("m1")).thenReturn(message("m1", "ORG1"));
        when(receiverMapper.selectList(any())).thenReturn(List.of(receiver("m1", "user-2")));

        assertThrows(ResponseStatusException.class,
                () -> service.markRead("d1", "user-1", "ORG1", false));
    }

    private SendMessageRequest requestWithoutKey() {
        SendMessageRequest req = request();
        req.setIdempotencyKey(null);
        return req;
    }

    private MsgDelivery delivery(String id, String messageId, String receiverId) {
        MsgDelivery delivery = new MsgDelivery();
        delivery.setId(id);
        delivery.setMessageId(messageId);
        delivery.setReceiverId(receiverId);
        delivery.setChannel("WEB");
        delivery.setPayload("{}");
        delivery.setAttempts(0);
        delivery.setCreatedAt(LocalDateTime.now());
        delivery.setUpdatedAt(LocalDateTime.now());
        return delivery;
    }

    @Test
    @SuppressWarnings("unchecked")
    void defaultIdempotencyKeyDoesNotSwallowRetrigger() {
        List<MsgMessage> inserted = new ArrayList<>();
        when(messageMapper.selectOne(any())).thenReturn(null);
        when(sysUserRefMapper.findById("user-1")).thenReturn(null);
        doAnswer(invocation -> {
            inserted.add(invocation.getArgument(0));
            return null;
        }).when(messageMapper).insert(any(MsgMessage.class));
        when(deliveryMapper.selectList(any())).thenReturn(List.<MsgDelivery>of());

        service.create(requestWithoutKey(), "tester", "ORG");
        service.create(requestWithoutKey(), "tester", "ORG");

        assertEquals(2, inserted.size());
        assertNotEquals(inserted.get(0).getIdempotencyKey(), inserted.get(1).getIdempotencyKey());
    }

    @Test
    @SuppressWarnings("unchecked")
    void longIdempotencyKeyIsHashedToFitColumn() {
        List<MsgMessage> inserted = new ArrayList<>();
        when(messageMapper.selectOne(any())).thenReturn(null);
        when(sysUserRefMapper.findById("user-1")).thenReturn(null);
        doAnswer(invocation -> {
            inserted.add(invocation.getArgument(0));
            return null;
        }).when(messageMapper).insert(any(MsgMessage.class));
        when(deliveryMapper.selectList(any())).thenReturn(List.<MsgDelivery>of());

        SendMessageRequest req = requestWithoutKey();
        req.setIdempotencyKey("x".repeat(200));
        service.create(req, "tester", "ORG");

        assertEquals(1, inserted.size());
        assertTrue(inserted.get(0).getIdempotencyKey().startsWith("h:"));
        assertTrue(inserted.get(0).getIdempotencyKey().length() <= 128);
    }

    @Test
    @SuppressWarnings("unchecked")
    void dispatchDueRetriesClaimsAndSends() {
        MsgMessage message = message("m1", "ORG1");
        message.setStatus("SENDING");
        message.setTemplateParams("{}");
        MsgDelivery due = delivery("d1", "m1", "r1");
        due.setStatus("PENDING");
        due.setAttempts(1);
        due.setNextRetryAt(LocalDateTime.now().minusMinutes(1));
        MsgReceiver receiver = new MsgReceiver();
        receiver.setId("r1");
        receiver.setUserId("user-1");

        when(deliveryMapper.selectList(any())).thenAnswer(i -> new ArrayList<>(List.of(due)));
        when(messageMapper.selectById("m1")).thenReturn(message);
        when(receiverMapper.selectById("r1")).thenReturn(receiver);
        when(deliveryMapper.update(any(), any())).thenReturn(1);
        when(messageMapper.update(any(), any())).thenReturn(1);

        int count = service.dispatchDueRetries();

        assertEquals(1, count);
        assertEquals("SENT", due.getStatus());
        assertEquals(2, due.getAttempts());
        verify(sysMessageMapper).insert(any(SysMessage.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void claimConflictSkipsChannelSend() {
        MsgMessage message = message("m1", "ORG1");
        message.setStatus("SENDING");
        MsgDelivery due = delivery("d1", "m1", "r1");
        due.setStatus("PENDING");
        when(deliveryMapper.selectList(any())).thenAnswer(i -> new ArrayList<>(List.of(due)));
        when(messageMapper.selectById("m1")).thenReturn(message);
        when(deliveryMapper.update(any(), any())).thenReturn(0);

        int count = service.dispatchDueRetries();

        assertEquals(1, count);
        assertEquals("PENDING", due.getStatus());
        verify(sysMessageMapper, never()).insert(any(SysMessage.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void recoverStaleSendingResetsToPending() {
        MsgDelivery stale = delivery("d1", "m1", "r1");
        stale.setStatus("SENDING");
        stale.setUpdatedAt(LocalDateTime.now().minusMinutes(30));
        when(deliveryMapper.selectList(any())).thenReturn(List.of(stale));
        when(deliveryMapper.update(any(), any())).thenReturn(1);

        assertEquals(1, service.recoverStaleSending());
        verify(deliveryMapper).update(any(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void scheduledDispatchSkipsMessagesClaimedElsewhere() {
        MsgMessage message = message("m1", "ORG1");
        message.setStatus("SCHEDULED");
        message.setSendTime(LocalDateTime.now().minusMinutes(1));
        when(messageMapper.selectList(any())).thenReturn(List.of(message));
        when(messageMapper.update(any(), any())).thenReturn(0);

        assertEquals(0, service.dispatchScheduled());
        verify(deliveryMapper, never()).selectList(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void cancelUsesConditionalUpdateAndStopsInFlightDeliveries() {
        MsgMessage message = message("m1", "ORG1");
        message.setStatus("SENDING");
        when(messageMapper.selectById("m1")).thenReturn(message);
        when(receiverMapper.selectList(any())).thenReturn(List.of());
        when(messageMapper.update(any(), any())).thenReturn(1);
        when(deliveryMapper.update(any(), any())).thenReturn(1);

        service.cancel("m1", "user-1", "ORG1", false);

        verify(messageMapper, never()).updateById(any(MsgMessage.class));
        verify(deliveryMapper).update(any(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void createWithoutReceiversIsSentAndVisibleToOrg() {
        List<MsgMessage> insertedMessages = new ArrayList<>();
        when(messageMapper.selectOne(any())).thenReturn(null);
        doAnswer(invocation -> {
            insertedMessages.add(invocation.getArgument(0));
            return null;
        }).when(messageMapper).insert(any(MsgMessage.class));
        when(deliveryMapper.selectList(any())).thenReturn(List.<MsgDelivery>of());

        SendMessageRequest req = requestWithoutKey();
        req.setReceivers(List.of());
        req.setChannels(List.of());

        MessageVO vo = service.create(req, "system", "ORG1");

        assertEquals("SENT", vo.getStatus());
        verify(receiverMapper, never()).insert(any(MsgReceiver.class));
        verify(deliveryMapper, never()).insert(any(MsgDelivery.class));
        assertEquals(1, insertedMessages.size());
        assertEquals("ORG1", insertedMessages.get(0).getOrgCode());

        when(messageMapper.selectList(any())).thenReturn(insertedMessages);
        when(receiverMapper.selectList(any())).thenReturn(List.of());
        assertEquals(1, service.list(null, null, null, null, "ORG1", "user-1", false).size());
        assertEquals(0, service.list(null, null, null, null, "ORG2", "user-2", false).size());
    }

    @Test
    @SuppressWarnings("unchecked")
    void createWithoutReceiversRejectsExplicitReceiverForgery() {
        SendMessageRequest req = requestWithoutKey();
        req.setReceivers(List.of());
        req.setOrgCode("FORGED");

        service.create(req, "system", "ORG1");

        org.mockito.ArgumentCaptor<MsgMessage> captor = org.mockito.ArgumentCaptor.forClass(MsgMessage.class);
        verify(messageMapper).insert(captor.capture());
        assertEquals("ORG1", captor.getValue().getOrgCode());
    }
}
