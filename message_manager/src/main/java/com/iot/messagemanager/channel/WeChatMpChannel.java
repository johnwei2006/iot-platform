package com.iot.messagemanager.channel;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.messagemanager.config.ChannelConfigService;
import com.iot.messagemanager.config.ChannelProperties;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.Map;

/** 微信公众号模板消息渠道。 */
@Component
public class WeChatMpChannel implements MessageChannel {

    private static final String SEND_URL = "https://api.weixin.qq.com/cgi-bin/message/template/send?access_token=";

    private final ChannelConfigService configService;
    private final ChannelProperties properties;
    private final WeChatTokenService tokenService;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    public WeChatMpChannel(ChannelConfigService configService, ChannelProperties properties,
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
        return "WECHAT_MP";
    }

    @Override
    public ChannelSendResult send(DeliveryContext context) {
        if (!configService.isEnabled(code())) {
            return ChannelSendResult.fail("WECHAT_MP 渠道已禁用");
        }
        String openid = context.getReceiver() == null ? null : context.getReceiver().getOpenid();
        if (!StringUtils.hasText(openid)) {
            return ChannelSendResult.fail("缺少 openid");
        }
        String templateId = context.getDelivery().getTemplateId();
        if (!StringUtils.hasText(templateId)) {
            return ChannelSendResult.fail("缺少微信模板 ID");
        }
        try {
            String token = tokenService.accessToken(properties.getWechatMp().getAppId(),
                    properties.getWechatMp().getSecret());
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("touser", openid);
            body.put("template_id", templateId);
            String url = TemplateRenderer.schemaValue(context.getTemplateSchema(), "url");
            if (StringUtils.hasText(url)) body.put("url", url);
            body.put("data", TemplateRenderer.wechatData(context.getParams(), true));

            String response = restClient.post()
                    .uri(SEND_URL + token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(objectMapper.writeValueAsString(body))
                    .retrieve()
                    .body(String.class);
            Map<?, ?> json = objectMapper.readValue(response, Map.class);
            Object errcode = json.get("errcode");
            if (errcode != null && !"0".equals(String.valueOf(errcode))) {
                return ChannelSendResult.fail("微信推送失败: " + json.get("errmsg"));
            }
            return ChannelSendResult.ok(String.valueOf(json.get("msgid")));
        } catch (Exception e) {
            return ChannelSendResult.fail("微信推送异常: " + e.getMessage());
        }
    }
}
