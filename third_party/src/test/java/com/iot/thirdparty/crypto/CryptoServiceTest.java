package com.iot.thirdparty.crypto;

import com.iot.thirdparty.config.ThirdPartyProperties;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** AES-256-GCM 加解密与主密钥必填校验。 */
public class CryptoServiceTest {

    private CryptoService service(String key) {
        ThirdPartyProperties properties = new ThirdPartyProperties();
        properties.setCryptoKey(key);
        return new CryptoService(properties);
    }

    @Test
    public void roundTripPreservesPlainText() {
        CryptoService service = service("unit-test-key");
        String plain = "mqtt-password-!@#中文";
        String cipher = service.encrypt(plain);

        assertNotNull(cipher);
        assertNotEquals(plain, cipher);
        assertEquals(plain, service.decrypt(cipher));
    }

    @Test
    public void encryptUsesRandomIv() {
        CryptoService service = service("unit-test-key");
        assertNotEquals(service.encrypt("same"), service.encrypt("same"));
    }

    @Test
    public void decryptWithWrongKeyFails() {
        String cipher = service("key-a").encrypt("secret");
        assertThrows(IllegalStateException.class, () -> service("key-b").decrypt(cipher));
    }

    @Test
    public void blankValuesPassThrough() {
        CryptoService service = service("unit-test-key");
        assertEquals("", service.encrypt(""));
        assertEquals(null, service.decrypt(null));
    }

    @Test
    public void missingCryptoKeyFailsStartup() {
        assertThrows(IllegalStateException.class, () -> service(""));
        assertThrows(IllegalStateException.class, () -> service("   "));
    }
}
