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
import org.springframework.web.client.RestTemplate;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 乐橙（大华）开放平台客户端（firm=2）。
 *
 * <p>开放平台请求体为 {@code {system, params, id}} 三段结构，system 内含 MD5 签名，
 * 见 {@link LcSigner}。签名依赖 appSecret，故每次调用都要带上 appId/appSecret。</p>
 *
 * <p>响应结构与萤石不同：业务码在 {@code result.code}（"0" 为成功），
 * 数据在 {@code result.data}。</p>
 *
 * <p>用到的开放平台接口：</p>
 * <ul>
 *   <li>{@code accessToken} —— 取访问令牌</li>
 *   <li>{@code bindDeviceChannelInfo} —— 查设备通道在线状态</li>
 *   <li>{@code bindDeviceLive} —— 取 HLS 直播地址</li>
 * </ul>
 */
@Component
public class LcCloudClient {

    private static final Logger log = LoggerFactory.getLogger(LcCloudClient.class);

    private static final String HOST = "https://openapi.lechange.cn";
    private static final String PATH_TOKEN = "/openapi/accessToken";
    private static final String PATH_CHANNEL_INFO = "/openapi/bindDeviceChannelInfo";
    private static final String PATH_LIVE = "/openapi/bindDeviceLive";
    private static final String PATH_PTZ = "/openapi/controlMovePTZ";
    private static final String PATH_SNAP = "/openapi/setDeviceSnap";

    /** 厂商枚举：乐橙。 */
    public static final int FIRM = 2;

    private final RestTemplate restTemplate;
    private final ObjectMapper mapper = new ObjectMapper();

    public LcCloudClient(RestTemplateBuilder builder) {
        this.restTemplate = RestTemplates.build(builder, 3000, 8000);
    }

    /** 令牌结果。 */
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
    public Token fetchToken(String appId, String appSecret) {
        Map<String, Object> body = LcSigner.body(appId, appSecret, new LinkedHashMap<String, Object>());
        JsonNode root = postJson(PATH_TOKEN, body);
        JsonNode result = requireResult(root, "乐橙取令牌");
        JsonNode data = result.path("data");
        String token = data.path("accessToken").asText(null);
        if (token == null || token.isEmpty()) {
            throw new IllegalStateException("乐橙取令牌失败：响应缺少 accessToken");
        }
        return new Token(token, data.path("expireTime").asLong(0L));
    }

    /**
     * 查询设备通道在线状态。
     *
     * @return 1 在线 / 0 离线
     */
    public int fetchDeviceStatus(String appId, String appSecret, String accessToken,
                                 String deviceSerial, String channelNo) {
        Map<String, Object> params = new LinkedHashMap<String, Object>();
        params.put("token", accessToken);
        params.put("deviceId", deviceSerial);
        params.put("channelId", channelNo == null || channelNo.isEmpty() ? "1" : channelNo);

        JsonNode root = postJson(PATH_CHANNEL_INFO, LcSigner.body(appId, appSecret, params));
        JsonNode result = requireResult(root, "乐橙查设备状态");
        String online = result.path("data").path("channelOnline").asText(null);
        return "online".equalsIgnoreCase(online) ? 1 : 0;
    }

    /**
     * 取 HLS 直播地址。
     *
     * @param quality 1=高清主码流 2=流畅子码流
     */
    public String fetchLiveAddress(String appId, String appSecret, String accessToken,
                                   String deviceSerial, String channelNo, int quality) {
        Map<String, Object> params = new LinkedHashMap<String, Object>();
        params.put("deviceId", deviceSerial);
        params.put("channelId", channelNo == null || channelNo.isEmpty() ? "1" : channelNo);
        params.put("token", accessToken);
        // 乐橙码流类型：0=高清主码流，1=标清辅码流
        params.put("streamId", quality == 1 ? 0 : 1);

        JsonNode root = postJson(PATH_LIVE, LcSigner.body(appId, appSecret, params));
        JsonNode result = requireResult(root, "乐橙取流地址");
        JsonNode streams = result.path("data").path("streams");
        if (!streams.isArray() || streams.size() == 0) {
            throw new IllegalStateException("乐橙取流地址失败：响应缺少 streams");
        }
        String url = streams.get(0).path("hls").asText(null);
        if (url == null || url.isEmpty()) {
            throw new IllegalStateException("乐橙取流地址失败：响应缺少 hls 地址");
        }
        return url;
    }

    /** 云台控制：operation 由前端传入（如 left/right/up/down/zoomIn/zoomOut）。 */
    public void controlPtz(String appId, String appSecret, String accessToken,
                           String deviceSerial, String channelNo, String operation, int duration) {
        Map<String, Object> params = new LinkedHashMap<String, Object>();
        params.put("token", accessToken);
        params.put("deviceId", deviceSerial);
        params.put("channelId", channelNo == null || channelNo.isEmpty() ? "1" : channelNo);
        params.put("operation", operation);
        params.put("duration", duration);
        JsonNode root = postJson(PATH_PTZ, LcSigner.body(appId, appSecret, params));
        requireResult(root, "乐橙云台控制");
    }

    /** 抓图并返回图片 URL。 */
    public String capture(String appId, String appSecret, String accessToken,
                          String deviceSerial, String channelNo) {
        Map<String, Object> params = new LinkedHashMap<String, Object>();
        params.put("token", accessToken);
        params.put("deviceId", deviceSerial);
        params.put("channelId", channelNo == null || channelNo.isEmpty() ? "1" : channelNo);
        JsonNode root = postJson(PATH_SNAP, LcSigner.body(appId, appSecret, params));
        JsonNode result = requireResult(root, "乐橙抓图");
        String url = result.path("data").path("snapUrl").asText(null);
        if (url == null || url.isEmpty()) {
            url = result.path("data").path("url").asText(null);
        }
        if (url == null || url.isEmpty()) {
            throw new IllegalStateException("乐橙抓图失败：响应缺少图片地址");
        }
        return url;
    }

    /**
     * 取业务结果节点：校验 {@code result.code == "0"} 并返回 result。
     */
    private JsonNode requireResult(JsonNode root, String action) {
        if (root == null || root.isMissingNode()) {
            throw new IllegalStateException(action + "失败：无响应");
        }
        JsonNode result = root.path("result");
        String code = result.path("code").asText(null);
        if (!"0".equals(code)) {
            String msg = result.path("msg").asText(root.toString());
            throw new IllegalStateException(action + "失败：" + msg);
        }
        return result;
    }

    /** JSON POST。 */
    private JsonNode postJson(String path, Map<String, Object> body) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            JsonNode root = restTemplate.postForObject(HOST + path,
                    new HttpEntity<>(body, headers), JsonNode.class);
            if (root != null && root.isTextual()) {
                return mapper.readTree(root.asText());
            }
            return root;
        } catch (Exception e) {
            log.warn("乐橙接口调用失败 path={} err={}", path, e.getMessage());
            throw new IllegalStateException("乐橙接口调用失败：" + e.getMessage(), e);
        }
    }
}
