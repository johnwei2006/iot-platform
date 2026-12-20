package com.iot.messagemanager.admin;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.iot.messagemanager.mapper.MsgDeliveryMapper;
import com.iot.messagemanager.mapper.MsgMessageEventMapper;
import com.iot.messagemanager.mapper.MsgMessageMapper;
import com.iot.messagemanager.mapper.MsgReceiverMapper;
import com.iot.messagemanager.model.MsgDelivery;
import com.iot.messagemanager.model.MsgMessage;
import com.iot.messagemanager.model.MsgMessageEvent;
import com.iot.messagemanager.model.MsgReceiver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MessageAdminServiceTest {

    @Mock private MsgMessageMapper messageMapper;
    @Mock private MsgReceiverMapper receiverMapper;
    @Mock private MsgDeliveryMapper deliveryMapper;
    @Mock private MsgMessageEventMapper eventMapper;

    private MessageAdminService service;

    @BeforeEach
    void setUp() {
        service = new MessageAdminService(messageMapper, receiverMapper, deliveryMapper, eventMapper);
    }

    private MsgMessage message(String id, String orgCode) {
        MsgMessage message = new MsgMessage();
        message.setId(id);
        message.setOrgCode(orgCode);
        message.setBizType("ALARM");
        message.setStatus("PARTIAL");
        message.setTitle("温度超限");
        message.setCreator("platform_java");
        return message;
    }

    private MsgDelivery delivery(String id, String messageId, String receiverId, String status) {
        MsgDelivery delivery = new MsgDelivery();
        delivery.setId(id);
        delivery.setMessageId(messageId);
        delivery.setReceiverId(receiverId);
        delivery.setChannel("WEB");
        delivery.setStatus(status);
        return delivery;
    }

    @Test
    @SuppressWarnings("unchecked")
    void pageMessagesAggregatesReceiverAndDeliveryCounts() {
        Page<MsgMessage> page = new Page<>(1, 20);
        page.setRecords(List.of(message("m1", "000001")));
        page.setTotal(1);
        when(messageMapper.selectPage(any(), any())).thenReturn(page);
        when(deliveryMapper.selectList(any())).thenReturn(List.of(
                delivery("d1", "m1", "r1", "SENT"),
                delivery("d2", "m1", "r2", "FAILED")));

        Map<String, Object> result = service.pageMessages(1, 20, null, null, null, null, null, null, null);

        assertEquals(1L, result.get("total"));
        Map<String, Object> row = ((List<Map<String, Object>>) result.get("records")).get(0);
        assertEquals(2, row.get("receiverCount"));
        assertEquals(1L, row.get("sentCount"));
        assertEquals(1L, row.get("failedCount"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void detailIncludesReceiversDeliveriesAndEvents() {
        when(messageMapper.selectById("m1")).thenReturn(message("m1", "000001"));
        when(receiverMapper.selectList(any())).thenReturn(List.of(new MsgReceiver()));
        when(deliveryMapper.selectList(any())).thenReturn(List.of(delivery("d1", "m1", "r1", "SENT")));
        MsgMessageEvent event = new MsgMessageEvent();
        event.setMessageId("m1");
        when(eventMapper.selectList(any())).thenReturn(List.of(event));

        Map<String, Object> detail = service.detail("m1");

        assertEquals(1, ((List<?>) detail.get("receivers")).size());
        assertEquals(1, ((List<?>) detail.get("deliveries")).size());
        assertEquals(1, ((List<?>) detail.get("events")).size());
    }

    @Test
    @SuppressWarnings("unchecked")
    void statsGroupsByOrgChannelAndUser() {
        MsgReceiver receiver = new MsgReceiver();
        receiver.setId("r1");
        receiver.setMessageId("m1");
        receiver.setUserId("user-1");
        when(messageMapper.selectList(any())).thenReturn(List.of(
                message("m1", "000001"), message("m2", "000002")));
        when(receiverMapper.selectList(any())).thenReturn(List.of(receiver));
        when(deliveryMapper.selectList(any())).thenReturn(List.of(
                delivery("d1", "m1", "r1", "SENT"),
                delivery("d2", "m2", "r1", "FAILED")));

        Map<String, Object> stats = service.stats(null, null, null);

        assertEquals(2, stats.get("totalMessages"));
        assertEquals(1L, stats.get("sentCount"));
        assertEquals(1L, stats.get("failedCount"));
        List<Map<String, Object>> byOrg = (List<Map<String, Object>>) stats.get("byOrg");
        assertEquals(2, byOrg.size());
        List<Map<String, Object>> byChannel = (List<Map<String, Object>>) stats.get("byChannel");
        assertEquals("WEB", byChannel.get(0).get("name"));
        assertEquals(2L, byChannel.get(0).get("count"));
    }
}
