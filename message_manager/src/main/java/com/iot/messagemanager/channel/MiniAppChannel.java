package com.iot.messagemanager.channel;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.messagemanager.config.ChannelConfigService;
import com.iot.messagemanager.config.ChannelProperties;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.util.LinkedHashMap;
import java.util.Map;

/** 微信小程序订阅消息渠道。订阅消息 data 只接受 value，不接受 color。 */
@Component
public class MiniAppChannel implements MessageChannel {

    private static final String SEND_URL = "https://api.weixin.qq.com/cgi-bin/message/subscribe/send?access_token=";

    private final ChannelConfigService configService;
    private final ChannelProperties properties;
    private final WeChatTokenService tokenService;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    public MiniAppChannel(ChannelConfigService configService, ChannelProperties properties,
                          WeChatTokenService tokenService, ObjectMapper objectMapper,
                          RestClient.Builder restClientBuilder) {
        this.configService = configService;
        this.properties = properties;
        this.tokenService = tokenService;
        this.objectMapper = objectMapper;
        this.restClient = restClientBuilder.build();
    }

    @Override
    public String code() {
        return "MINI_APP";
    }

    @Override
    public ChannelSendResult send(DeliveryContext context) {
        if (!configService.isEnabled(code())) {
            return ChannelSendResult.fail("MINI_APP 渠道已禁用");
        }
        String openid = context.getReceiver() == null ? null : context.getReceiver().getOpenid();
        if (!StringUtils.hasText(openid)) {
            return ChannelSendResult.fail("缺少小程序 openid");
        }
        String templateId = context.getDelivery().getTemplateId();
        if (!StringUtils.hasText(templateId)) {
            return ChannelSendResult.fail("缺少小程序订阅消息模板 ID");
        }
        try {
            String token = tokenService.accessToken(properties.getMiniApp().getAppId(),
                    properties.getMiniApp().getSecret());
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("touser", openid);
            body.put("template_id", templateId);
            String page = TemplateRenderer.schemaValue(context.getTemplateSchema(), "page");
            if (StringUtils.hasText(page)) body.put("page", page);
            body.put("data", TemplateRenderer.wechatData(context.getParams(), false));
            body.put("miniprogram_state", "formal");
            body.put("lang", "zh_CN");

            String response = restClient.post()
                    .uri(SEND_URL + token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(objectMapper.writeValueAsString(body))
                    .retrieve()
                    .body(String.class);
            Map<?, ?> json = objectMapper.readValue(response, Map.class);
            Object errcode = json.get("errcode");
            if (errcode != null && !"0".equals(String.valueOf(errcode))) {
                return ChannelSendResult.fail("小程序订阅消息推送失败: " + json.get("errmsg"));
            }
            return ChannelSendResult.ok(String.valueOf(json.get("msgid")));
        } catch (Exception e) {
            return ChannelSendResult.fail("小程序订阅消息异常: " + e.getMessage());
        }
    }
}
