package com.iot.thirdparty.crypto;

import com.iot.thirdparty.config.ThirdPartyProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * AES-256-GCM 加解密：接入点密钥（mqtt_password / api_key / secret / webhook_token）落库密文。
 *
 * <p>主密钥从环境变量 THIRD_PARTY_CRYPTO_KEY 注入（任意口令字符串，SHA-256 派生 256-bit key），
 * 不落盘、不进仓库。密文格式：base64(iv[12B] || ciphertext+tag[16B])。密钥轮换需重加密全部 *_enc 字段。</p>
 */
@Service
public class CryptoService {

    private static final Logger log = LoggerFactory.getLogger(CryptoService.class);
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public CryptoService(ThirdPartyProperties properties) {
        String secret = properties.getCryptoKey();
        if (secret == null || secret.trim().isEmpty()) {
            throw new IllegalStateException(
                    "THIRD_PARTY_CRYPTO_KEY is required: set env before starting third-party service");
        }
        try {
            byte[] keyBytes = MessageDigest.getInstance("SHA-256")
                    .digest(secret.trim().getBytes(StandardCharsets.UTF_8));
            this.key = new SecretKeySpec(keyBytes, "AES");
        } catch (Exception e) {
            throw new IllegalStateException("failed to derive crypto key", e);
        }
        log.info("crypto service initialized (AES-256-GCM)");
    }

    /** 明文 -> base64(iv || ciphertext+tag)；明文为空时原样返回。 */
    public String encrypt(String plain) {
        if (plain == null || plain.isEmpty()) {
            return plain;
        }
        try {
            byte[] iv = new byte[IV_LENGTH];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(encrypted, 0, out, iv.length, encrypted.length);
            return Base64.getEncoder().encodeToString(out);
        } catch (Exception e) {
            throw new IllegalStateException("encrypt failed", e);
        }
    }

    /** base64(iv || ciphertext+tag) -> 明文；密文为空时原样返回；解密失败抛 IllegalStateException。 */
    public String decrypt(String encoded) {
        if (encoded == null || encoded.isEmpty()) {
            return encoded;
        }
        try {
            byte[] data = Base64.getDecoder().decode(encoded);
            if (data.length <= IV_LENGTH) {
                throw new IllegalStateException("cipher text too short");
            }
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key,
                    new GCMParameterSpec(TAG_BITS, data, 0, IV_LENGTH));
            byte[] plain = cipher.doFinal(data, IV_LENGTH, data.length - IV_LENGTH);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("decrypt failed (wrong THIRD_PARTY_CRYPTO_KEY?)", e);
        }
    }
}
