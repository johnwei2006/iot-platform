package com.iot.platform.service.video;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.common.RestTemplates;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 萤石开放平台客户端（firm=1）。
 *
 * <p>裸 HTTP 调用，不引厂商 SDK：</p>
 * <ul>
 *   <li>取令牌 {@code POST https://open.ys7.com/api/lapp/token/get}，表单 appKey + appSecret</li>
 *   <li>设备状态 {@code POST https://open.ys7.com/api/lapp/device/info}，表单 accessToken + deviceSerial</li>
 *   <li>取流地址 {@code POST https://open.ys7.com/api/lapp/v2/live/address/get}，表单 accessToken / deviceSerial / channelNo / protocol / quality / type</li>
 * </ul>
 */
@Component
public class YsCloudClient {

    private static final Logger log = LoggerFactory.getLogger(YsCloudClient.class);

    private static final String URL_TOKEN = "https://open.ys7.com/api/lapp/token/get";
    private static final String URL_DEVICE_INFO = "https://open.ys7.com/api/lapp/device/info";
    private static final String URL_LIVE_ADDRESS = "https://open.ys7.com/api/lapp/v2/live/address/get";

    /** 厂商枚举：萤石。 */
    public static final int FIRM = 1;

    private final RestTemplate restTemplate;
    private final ObjectMapper mapper = new ObjectMapper();

    public YsCloudClient(RestTemplateBuilder builder) {
        this.restTemplate = RestTemplates.build(builder, 3000, 8000);
    }

    /** 令牌结果：token 与过期时间（毫秒时间戳）。 */
    public static class Token {
        private final String accessToken;
        private final long expireTime;

        public Token(String accessToken, long expireTime) {
            this.accessToken = accessToken;
            this.expireTime = expireTime;
        }

        public String getAccessToken() { return accessToken; }
        public long getExpireTime() { return expireTime; }
    }

    /** 取访问令牌。 */
    public Token fetchToken(String appKey, String appSecret) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<String, String>();
        form.add("appKey", appKey);
        form.add("appSecret", appSecret);

        JsonNode root = postForm(URL_TOKEN, form);
        if (root == null || !"200".equals(root.path("code").asText())) {
            throw new IllegalStateException("萤石取令牌失败：" + message(root));
        }
        JsonNode data = root.path("data");
        String token = data.path("accessToken").asText(null);
        if (token == null || token.isEmpty()) {
            throw new IllegalStateException("萤石取令牌失败：响应缺少 accessToken");
        }
        return new Token(token, data.path("expireTime").asLong(0L));
    }

    /**
     * 查询设备在线状态。
     *
     * @return 1 在线 / 0 离线
     */
    public int fetchDeviceStatus(String accessToken, String deviceSerial) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<String, String>();
        form.add("accessToken", accessToken);
        form.add("deviceSerial", deviceSerial);

        JsonNode root = postForm(URL_DEVICE_INFO, form);
        if (root == null || !"200".equals(root.path("code").asText())) {
            throw new IllegalStateException("萤石查设备状态失败：" + message(root));
        }
        return root.path("data").path("status").asInt(0);
    }

    /**
     * 取直播/回放地址。
     *
     * @param protocol 1=ezopen 2=hls 3=rtmp 4=flv
     * @param quality  1=高清主码流 2=流畅子码流
     * @param type     1=预览(实时) 2=本地回放 3=云回放
     */
    public String fetchLiveAddress(String accessToken, String deviceSerial, String channelNo,
                                   int protocol, int quality, int type) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<String, String>();
        form.add("accessToken", accessToken);
        form.add("deviceSerial", deviceSerial);
        form.add("channelNo", channelNo == null || channelNo.isEmpty() ? "1" : channelNo);
        form.add("protocol", String.valueOf(protocol));
        form.add("quality", String.valueOf(quality));
        form.add("type", String.valueOf(type));

        JsonNode root = postForm(URL_LIVE_ADDRESS, form);
        if (root == null || !"200".equals(root.path("code").asText())) {
            throw new IllegalStateException("萤石取流地址失败：" + message(root));
        }
        String url = root.path("data").path("url").asText(null);
        if (url == null || url.isEmpty()) {
            throw new IllegalStateException("萤石取流地址失败：响应缺少 url");
        }
        return url;
    }

    /** 表单 POST（application/x-www-form-urlencoded）。 */
    private JsonNode postForm(String url, MultiValueMap<String, String> form) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            JsonNode root = restTemplate.postForObject(url, new HttpEntity<>(form, headers), JsonNode.class);
            if (root != null && root.isTextual()) {
                return mapper.readTree(root.asText());
            }
            return root;
        } catch (Exception e) {
            log.warn("萤石接口调用失败 url={} err={}", url, e.getMessage());
            throw new IllegalStateException("萤石接口调用失败：" + e.getMessage(), e);
        }
    }

    /** 提取云平台返回的错误信息。 */
    static String message(JsonNode root) {
        if (root == null) {
            return "无响应";
        }
        String msg = root.path("msg").asText(null);
        return msg == null || msg.isEmpty() ? root.toString() : msg;
    }

    /** 供乐橙客户端复用的通用 POST JSON 能力。 */
    RestTemplate restTemplate() {
        return restTemplate;
    }

    ObjectMapper mapper() {
        return mapper;
    }

    /** 构造 JSON 请求体（乐橙用）。 */
    static Map<String, Object> newBody() {
        return new LinkedHashMap<String, Object>();
    }

    /** 构造请求 id。 */
    static String newRequestId() {
        return UUID.randomUUID().toString();
    }
}
