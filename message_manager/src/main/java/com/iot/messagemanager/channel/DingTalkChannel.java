package com.iot.messagemanager.channel;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.messagemanager.config.ChannelConfigService;
import com.iot.messagemanager.config.ChannelProperties;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 钉钉群机器人渠道：支持 @手机号，支持加签。 */
@Component
public class DingTalkChannel implements MessageChannel {

    private final ChannelConfigService configService;
    private final ChannelProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    public DingTalkChannel(ChannelConfigService configService, ChannelProperties properties,
                           ObjectMapper objectMapper, RestClient.Builder restClientBuilder) {
        this.configService = configService;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.restClient = restClientBuilder.build();
    }

    @Override
    public String code() {
        return "DINGTALK";
    }

    @Override
    public ChannelSendResult send(DeliveryContext context) {
        if (!configService.isEnabled(code())) {
            return ChannelSendResult.fail("DINGTALK 渠道已禁用");
        }
        String webhook = properties.getDingtalk().getWebhook();
        if (!StringUtils.hasText(webhook)) {
            return ChannelSendResult.fail("钉钉 webhook 未配置");
        }
        try {
            String url = webhook;
            String secret = properties.getDingtalk().getSecret();
            if (StringUtils.hasText(secret)) {
                String timestamp = String.valueOf(System.currentTimeMillis());
                url += "&timestamp=" + timestamp + "&sign=" + sign(secret, timestamp);
            }
            String response = restClient.post()
                    .uri(url)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(objectMapper.writeValueAsString(buildPayload(context)))
                    .retrieve()
                    .body(String.class);
            Map<?, ?> json = objectMapper.readValue(response, Map.class);
            Object errcode = json.get("errcode");
            if (errcode != null && !"0".equals(String.valueOf(errcode))) {
                return ChannelSendResult.fail("钉钉推送失败: " + json.get("errmsg"));
            }
            return ChannelSendResult.ok(String.valueOf(json.get("errcode")));
        } catch (Exception e) {
            return ChannelSendResult.fail("钉钉推送异常: " + e.getMessage());
        }
    }

    /** 构建钉钉 markdown 报文，供单元测试直接验证。 */
    public static Map<String, Object> buildPayload(DeliveryContext context) {
        Map<String, Object> params = context.getParams() == null ? Map.of() : context.getParams();
        String prefix = TemplateRenderer.schemaValue(context.getTemplateSchema(), "titlePrefix");
        if (!StringUtils.hasText(prefix)) prefix = "钉钉消息推送";
        String title = firstText(params, "title", "subTitle");
        if (!StringUtils.hasText(title)) title = context.getMessage() == null ? "消息通知" : context.getMessage().getTitle();

        StringBuilder text = new StringBuilder("### ").append(prefix).append("-").append(title).append("\n\n");
        if (context.getMessage() != null && StringUtils.hasText(context.getMessage().getContent())) {
            text.append(context.getMessage().getContent()).append("\n\n");
        }
        for (Map.Entry<String, Object> entry : params.entrySet()) {
            if (entry.getKey().equals("title") || entry.getKey().equals("subTitle") || entry.getKey().equals("atMobiles")) {
                continue;
            }
            text.append("- ").append(entry.getKey()).append(": ").append(entry.getValue()).append("\n");
        }

        Map<String, Object> markdown = new LinkedHashMap<>();
        markdown.put("title", title);
        markdown.put("text", text.toString());

        List<String> atMobiles = new ArrayList<>();
        Object configured = params.get("atMobiles");
        if (configured instanceof List<?> list) {
            list.forEach(m -> atMobiles.add(String.valueOf(m)));
        }
        if (context.getReceiver() != null && StringUtils.hasText(context.getReceiver().getPhone())) {
            atMobiles.add(context.getReceiver().getPhone());
        }
        Map<String, Object> at = new LinkedHashMap<>();
        at.put("atMobiles", atMobiles);
        at.put("isAtAll", Boolean.parseBoolean(String.valueOf(params.getOrDefault("isAtAll", false))));

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("msgtype", "markdown");
        payload.put("markdown", markdown);
        payload.put("at", at);
        return payload;
    }

    /** 钉钉加签：timestamp + "\n" + secret 做 HMAC-SHA256 后 Base64 并 URL 编码。 */
    public static String sign(String secret, String timestamp) throws Exception {
        String stringToSign = timestamp + "\n" + secret;
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] bytes = mac.doFinal(stringToSign.getBytes(StandardCharsets.UTF_8));
        return URLEncoder.encode(Base64.getEncoder().encodeToString(bytes), StandardCharsets.UTF_8);
    }

    private static String firstText(Map<String, Object> params, String... keys) {
        for (String key : keys) {
            Object value = params.get(key);
            if (value != null && StringUtils.hasText(String.valueOf(value))) {
                return String.valueOf(value);
            }
        }
        return null;
    }
}
