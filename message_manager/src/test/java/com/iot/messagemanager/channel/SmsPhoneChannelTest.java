package com.iot.messagemanager.channel;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.messagemanager.config.ChannelConfigService;
import com.iot.messagemanager.config.ChannelProperties;
import com.iot.messagemanager.model.MsgMessage;
import com.iot.messagemanager.model.MsgReceiver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.RestClient;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SmsPhoneChannelTest {

    @Mock private ChannelConfigService configService;
    @Mock private RestClient.Builder restClientBuilder;
    @Mock private RestClient restClient;

    private DeliveryContext context() {
        MsgMessage message = new MsgMessage();
        message.setTitle("温度超限");
        message.setContent("38.5℃");

        MsgReceiver receiver = new MsgReceiver();
        receiver.setPhone("13800000000");

        DeliveryContext context = new DeliveryContext();
        context.setMessage(message);
        context.setReceiver(receiver);
        context.setParams(Map.of("level", "3"));
        return context;
    }

    @Test
    void smsDisabledByChannelConfig() {
        when(configService.isEnabled("SMS")).thenReturn(false);
        when(restClientBuilder.build()).thenReturn(restClient);
        ChannelProperties properties = new ChannelProperties();

        ChannelSendResult result = new SmsChannel(configService, properties,
                new ObjectMapper(), restClientBuilder).send(context());

        assertFalse(result.isSuccess());
        assertEquals("SMS 渠道已禁用", result.getFailReason());
    }

    @Test
    void smsMissingWebhookFailsClearly() {
        when(configService.isEnabled("SMS")).thenReturn(true);
        when(restClientBuilder.build()).thenReturn(restClient);
        ChannelProperties properties = new ChannelProperties();

        ChannelSendResult result = new SmsChannel(configService, properties,
                new ObjectMapper(), restClientBuilder).send(context());

        assertFalse(result.isSuccess());
        assertEquals("SMS 供应商 webhook 未配置", result.getFailReason());
    }

    @Test
    void smsPayloadKeepsVendorNeutralFields() {
        Map<String, Object> payload = SmsChannel.buildPayload(context(), "iot");

        assertEquals("13800000000", payload.get("phone"));
        assertEquals("38.5℃", payload.get("content"));
        assertEquals("iot", payload.get("from"));
        assertTrue(((Map<?, ?>) payload.get("params")).containsKey("level"));
    }

    @Test
    void phonePayloadKeepsVendorNeutralFields() {
        Map<String, Object> payload = PhoneChannel.buildPayload(context());

        assertEquals("13800000000", payload.get("phone"));
        assertEquals("温度超限", payload.get("title"));
    }
}
