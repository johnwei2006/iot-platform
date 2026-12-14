package com.iot.platform.service.video;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 乐橙（大华）开放平台请求签名。
 *
 * <p>签名算法：{@code MD5("time:{time},nonce:{nonce},appSecret:{appSecret}")}，
 * 请求体为 {@code {system:{ver,sign,appId,nonce,time}, params:{...}, id:""}} 三段结构。
 * appSecret 只参与签名、不放进 params。</p>
 *
 * <p>本仓库不引 commons-codec，MD5 用 JDK 自带的 MessageDigest 手写。</p>
 */
public final class LcSigner {

    private LcSigner() {
    }

    /**
     * 计算签名。
     *
     * @param time      秒级时间戳
     * @param nonce     随机串（UUID）
     * @param appSecret 开放平台密钥
     */
    public static String sign(long time, String nonce, String appSecret) {
        String raw = "time:" + time + ",nonce:" + nonce + ",appSecret:" + appSecret;
        return md5Hex(raw);
    }

    /**
     * 构造完整的开放平台请求体。
     *
     * @param appId     开放平台 appId（即 appKey）
     * @param appSecret 开放平台密钥，只参与签名
     * @param params    业务参数
     */
    public static Map<String, Object> body(String appId, String appSecret, Map<String, Object> params) {
        long time = System.currentTimeMillis() / 1000L;
        String nonce = UUID.randomUUID().toString();

        Map<String, Object> system = new LinkedHashMap<String, Object>();
        system.put("ver", "1.0");
        system.put("sign", sign(time, nonce, appSecret));
        system.put("appId", appId);
        system.put("nonce", nonce);
        system.put("time", time);

        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("system", system);
        body.put("params", params == null ? new LinkedHashMap<String, Object>() : params);
        body.put("id", UUID.randomUUID().toString());
        return body;
    }

    /** MD5 十六进制小写。 */
    public static String md5Hex(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] bytes = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("MD5 计算失败", e);
        }
    }
}
