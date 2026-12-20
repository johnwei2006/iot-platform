package com.iot.messagemanager;

import com.iot.messagemanager.channel.DeliveryContext;
import com.iot.messagemanager.channel.DingTalkChannel;
import com.iot.messagemanager.channel.TemplateRenderer;
import com.iot.messagemanager.model.MsgDelivery;
import com.iot.messagemanager.model.MsgMessage;
import com.iot.messagemanager.model.MsgReceiver;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChannelRenderingTest {

    @Test
    void wechatDataMapsTitleAndRemark() {
        Map<String, Object> params = Map.of(
                "title", "温度超限",
                "deviceId", "DEV-1",
                "level", "3",
                "remarkVal", "请及时处理");

        Map<String, Object> data = TemplateRenderer.wechatData(params, true);

        assertEquals("温度超限", ((Map<?, ?>) data.get("first")).get("value"));
        assertEquals("DEV-1", ((Map<?, ?>) data.get("keyword1")).get("value"));
        assertEquals("请及时处理", ((Map<?, ?>) data.get("remark")).get("value"));
        assertEquals(TemplateRenderer.DEFAULT_COLOR, ((Map<?, ?>) data.get("first")).get("color"));
    }

    @Test
    void wechatDataSupportsLegacyDataArray() {
        Map<String, Object> item = Map.of("val", "DEV-9", "color", "#FF0000");
        Map<String, Object> params = Map.of("data", List.of(item), "title", "告警");

        Map<String, Object> data = TemplateRenderer.wechatData(params, true);

        assertEquals("DEV-9", ((Map<?, ?>) data.get("keyword1")).get("value"));
        assertEquals("#FF0000", ((Map<?, ?>) data.get("keyword1")).get("color"));
        assertEquals("告警", ((Map<?, ?>) data.get("first")).get("value"));
    }

    @Test
    void miniAppDataHasNoColor() {
        Map<String, Object> data = TemplateRenderer.wechatData(Map.of("title", "告警", "level", "3"), false);
        assertFalse(((Map<?, ?>) data.get("first")).containsKey("color"));
    }

    @Test
    void dingTalkPayloadIncludesAtMobiles() throws Exception {
        MsgMessage message = new MsgMessage();
        message.setTitle("温度超限");
        message.setContent("38.5℃");
        MsgReceiver receiver = new MsgReceiver();
        receiver.setPhone("13800000000");
        DeliveryContext context = new DeliveryContext();
        context.setMessage(message);
        context.setReceiver(receiver);
        context.setParams(Map.of("title", "告警标题", "level", "3"));
        context.setTemplateSchema("{\"titlePrefix\":\"钉钉消息推送\"}");
        context.setDelivery(new MsgDelivery());

        Map<String, Object> payload = DingTalkChannel.buildPayload(context);
        Map<?, ?> markdown = (Map<?, ?>) payload.get("markdown");
        Map<?, ?> at = (Map<?, ?>) payload.get("at");

        assertEquals("markdown", payload.get("msgtype"));
        assertEquals("告警标题", markdown.get("title"));
        assertTrue(String.valueOf(markdown.get("text")).contains("38.5℃"));
        assertTrue(((List<?>) at.get("atMobiles")).contains("13800000000"));
        assertEquals(Boolean.FALSE, at.get("isAtAll"));
        assertTrue(DingTalkChannel.sign("secret", "123456").length() > 0);
    }
}
