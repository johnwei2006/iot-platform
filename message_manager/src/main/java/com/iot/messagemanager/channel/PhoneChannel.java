package com.iot.messagemanager.channel;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.messagemanager.config.ChannelConfigService;
import com.iot.messagemanager.config.ChannelProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.util.LinkedHashMap;
import java.util.Map;

/** 电话/语音适配器：只依赖可配置 HTTP webhook，不内置真实供应商。 */
@Component
public class PhoneChannel extends HttpVendorChannel {

    private final ChannelProperties properties;

    public PhoneChannel(ChannelConfigService configService, ChannelProperties properties,
                        ObjectMapper objectMapper, RestClient.Builder restClientBuilder) {
        super(configService, objectMapper, restClientBuilder.build());
        this.properties = properties;
    }

    @Override
    public String code() {
        return "PHONE";
    }

    @Override
    public ChannelSendResult send(DeliveryContext context) {
        if (!configService.isEnabled(code())) {
            return ChannelSendResult.fail("PHONE 渠道已禁用");
        }
        String phone = context.getReceiver() == null ? null : context.getReceiver().getPhone();
        if (!StringUtils.hasText(phone)) {
            return ChannelSendResult.fail("缺少手机号");
        }
        return postJson(properties.getPhone().getWebhook(), properties.getPhone().getToken(),
                buildPayload(context), "PHONE 供应商 webhook 未配置");
    }

    public static Map<String, Object> buildPayload(DeliveryContext context) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("phone", context.getReceiver() == null ? null : context.getReceiver().getPhone());
        body.put("content", context.getMessage() == null ? null : context.getMessage().getContent());
        body.put("title", context.getMessage() == null ? null : context.getMessage().getTitle());
        body.put("params", context.getParams() == null ? Map.of() : context.getParams());
        return body;
    }
}
