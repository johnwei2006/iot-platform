package com.iot.platform.service.video;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 乐橙开放平台签名算法：{@code MD5("time:{t},nonce:{n},appSecret:{s}")}。
 *
 * <p>签名错了云平台会直接拒签，故用固定向量锁死算法。</p>
 */
public class LcSignerTest {

    /** 固定向量：md5("time:1700000000,nonce:fixed-nonce,appSecret:fixed-secret")。 */
    @Test
    public void signMatchesFixedVector() {
        String expected = LcSigner.md5Hex("time:1700000000,nonce:fixed-nonce,appSecret:fixed-secret");
        assertEquals(expected, LcSigner.sign(1700000000L, "fixed-nonce", "fixed-secret"));
        assertEquals(32, expected.length());
    }

    @Test
    public void signChangesWithEachInput() {
        String base = LcSigner.sign(1700000000L, "nonce", "secret");
        assertNotEquals(base, LcSigner.sign(1700000001L, "nonce", "secret"));
        assertNotEquals(base, LcSigner.sign(1700000000L, "nonce2", "secret"));
        assertNotEquals(base, LcSigner.sign(1700000000L, "nonce", "secret2"));
    }

    @Test
    public void md5HexMatchesKnownValue() {
        // md5("abc") = 900150983cd24fb0d6963f7d28e17f72
        assertEquals("900150983cd24fb0d6963f7d28e17f72", LcSigner.md5Hex("abc"));
        // md5("") = d41d8cd98f00b204e9800998ecf8427e
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", LcSigner.md5Hex(""));
    }

    @Test
    public void bodyHasThreeSectionsAndKeepsSecretOutOfParams() {
        Map<String, Object> params = new LinkedHashMap<String, Object>();
        params.put("token", "tk");
        params.put("deviceId", "dev");

        Map<String, Object> body = LcSigner.body("app-id", "app-secret", params);

        assertEquals(3, body.size());
        assertTrue(body.containsKey("system"));
        assertTrue(body.containsKey("params"));
        assertTrue(body.containsKey("id"));

        @SuppressWarnings("unchecked")
        Map<String, Object> system = (Map<String, Object>) body.get("system");
        assertEquals("1.0", system.get("ver"));
        assertEquals("app-id", system.get("appId"));
        assertTrue(system.containsKey("sign"));
        assertTrue(system.containsKey("nonce"));
        assertTrue(system.containsKey("time"));

        // appSecret 只参与签名，绝不能出现在请求体里
        assertTrue(!body.toString().contains("app-secret"));
        assertTrue(!system.toString().contains("app-secret"));
    }

    @Test
    public void bodySignatureMatchesItsOwnFields() {
        Map<String, Object> body = LcSigner.body("app-id", "app-secret", new LinkedHashMap<String, Object>());

        @SuppressWarnings("unchecked")
        Map<String, Object> system = (Map<String, Object>) body.get("system");
        long time = ((Number) system.get("time")).longValue();
        String nonce = String.valueOf(system.get("nonce"));
        String expected = LcSigner.sign(time, nonce, "app-secret");
        assertEquals(expected, system.get("sign"));
    }
}
