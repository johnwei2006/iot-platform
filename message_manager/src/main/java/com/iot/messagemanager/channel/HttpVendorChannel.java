package com.iot.messagemanager.channel;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.messagemanager.config.ChannelConfigService;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.util.Map;

/**
 * 无厂商绑定的 HTTP 供应商适配器基类。
 * 供应商只需接受 JSON POST 并返回标准 errcode/code/msgId，不内置任何真实厂商实现。
 */
public abstract class HttpVendorChannel implements MessageChannel {

    protected final ChannelConfigService configService;
    protected final ObjectMapper objectMapper;
    protected final RestClient restClient;

    protected HttpVendorChannel(ChannelConfigService configService, ObjectMapper objectMapper,
                                RestClient restClient) {
        this.configService = configService;
        this.objectMapper = objectMapper;
        this.restClient = restClient;
    }

    protected ChannelSendResult postJson(String webhook, String token, Map<String, Object> body,
                                         String missingConfigMessage) {
        if (!StringUtils.hasText(webhook)) {
            return ChannelSendResult.fail(missingConfigMessage);
        }
        try {
            var spec = restClient.post()
                    .uri(webhook)
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON);
            if (StringUtils.hasText(token)) {
                spec.header("Authorization", "Bearer " + token);
            }
            String response = spec.body(objectMapper.writeValueAsString(body))
                    .retrieve()
                    .body(String.class);
            return parseResponse(response);
        } catch (Exception e) {
            return ChannelSendResult.fail(code() + " 推送异常: " + e.getMessage());
        }
    }

    private ChannelSendResult parseResponse(String response) {
        if (!StringUtils.hasText(response)) {
            return ChannelSendResult.fail(code() + " 供应商响应为空");
        }
        try {
            Map<?, ?> json = objectMapper.readValue(response, Map.class);
            Object codeValue = first(json, "errcode", "code", "status");
            if (codeValue != null && !"0".equals(String.valueOf(codeValue))
                    && !"200".equals(String.valueOf(codeValue))) {
                return ChannelSendResult.fail(code() + " 推送失败: " + first(json, "errmsg", "message", "msg"));
            }
            Object success = json.get("success");
            if (success != null && !Boolean.parseBoolean(String.valueOf(success))) {
                return ChannelSendResult.fail(code() + " 推送失败: " + first(json, "message", "msg"));
            }
            Object id = first(json, "msgid", "msgId", "requestId", "id");
            return ChannelSendResult.ok(id == null ? response.trim() : String.valueOf(id));
        } catch (Exception e) {
            String normalized = response.trim().toLowerCase();
            if (normalized.contains("ok") || normalized.contains("success")) {
                return ChannelSendResult.ok(response.trim());
            }
            return ChannelSendResult.fail(code() + " 供应商响应格式不可识别: " + response);
        }
    }

    private static Object first(Map<?, ?> json, String... keys) {
        for (String key : keys) {
            Object value = json.get(key);
            if (value != null) {
                return value;
            }
        }
        return null;
    }
}
