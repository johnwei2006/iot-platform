package com.iot.thirdparty.control;

import com.iot.thirdparty.model.ThirdControlMapping;
import com.iot.thirdparty.model.ThirdDeviceMapping;
import com.iot.thirdparty.model.ThirdEndpoint;
import com.iot.thirdparty.mq.ThirdDownlinkMessage;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class TemplateRendererTest {

    private final TemplateRenderer renderer = new TemplateRenderer();

    @Test
    public void rendersStandardAndParamPlaceholders() {
        ThirdEndpoint endpoint = new ThirdEndpoint();
        endpoint.setExtraParams("{\"companyId\":\"C1\"}");
        ThirdDeviceMapping device = new ThirdDeviceMapping();
        device.setExternalDeviceId("E1");
        ThirdControlMapping mapping = new ThirdControlMapping();
        mapping.setExtraParams("{\"scene\":\"farm\"}");
        ThirdDownlinkMessage message = new ThirdDownlinkMessage();
        message.setExternalDeviceId("E1");
        message.setChannel(2);
        message.setValue(50);

        Map<String, Object> context = renderer.context(message, device, endpoint, mapping);
        String body = renderer.render("{\"deviceCode\":\"{externalId}\",\"companyId\":\"{param:companyId}\"," +
                "\"scene\":\"{scene}\",\"channel\":{channel},\"value\":{value},\"missing\":{unknown}}", context);

        assertTrue(body.contains("\"deviceCode\":\"E1\""));
        assertTrue(body.contains("\"companyId\":\"C1\""));
        assertTrue(body.contains("\"scene\":\"farm\""));
        assertTrue(body.contains("\"channel\":2"));
        assertTrue(body.contains("\"value\":50"));
        assertTrue(body.contains("\"missing\":null"));
    }

    @Test
    public void supportsValueDefaultAndEscapesStrings() {
        Map<String, Object> context = new LinkedHashMap<>();
        context.put("param:name", "a\"b\\c");

        assertEquals("9", renderer.render("{value:9}", context));
        assertEquals("a\\\"b\\\\c", renderer.render("{param:name}", context));
    }
}
