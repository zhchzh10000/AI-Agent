package com.wanji.know.agent.workbench;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * MCP 认证头 AES-GCM 加解密。未配置主密钥时保留明文并告警。
 */
@Component
@Slf4j
public class McpCredentialCipher {

    private static final String PREFIX = "ENC:";

    private static final int IV_BYTES = 12;

    private static final int TAG_BITS = 128;

    @Value("${wanji.agent.mcp.master-key:}")
    private String masterKey;

    private SecretKeySpec key;

    private final SecureRandom random = new SecureRandom();

    @PostConstruct
    void init() {
        if (masterKey == null || masterKey.isBlank()) {
            log.warn("未配置 wanji.agent.mcp.master-key，MCP 认证头将以明文存储");
            return;
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(masterKey.trim());
            if (bytes.length != 32) {
                throw new IllegalArgumentException("master-key 须为 Base64 编码的 32 字节");
            }
            key = new SecretKeySpec(bytes, "AES");
        } catch (Exception e) {
            log.error("MCP 主密钥配置无效，认证头将以明文存储: {}", e.getMessage());
        }
    }

    public String encrypt(String plainText) {
        if (plainText == null || plainText.isBlank() || plainText.startsWith(PREFIX) || key == null) {
            return plainText;
        }
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
            byte[] output = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, output, 0, iv.length);
            System.arraycopy(encrypted, 0, output, iv.length, encrypted.length);
            return PREFIX + Base64.getEncoder().encodeToString(output);
        } catch (Exception e) {
            throw new IllegalStateException("MCP 认证头加密失败: " + e.getMessage(), e);
        }
    }

    public String decrypt(String stored) {
        if (stored == null || stored.isBlank() || !stored.startsWith(PREFIX) || key == null) {
            return stored;
        }
        try {
            byte[] input = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
            byte[] iv = new byte[IV_BYTES];
            byte[] encrypted = new byte[input.length - IV_BYTES];
            System.arraycopy(input, 0, iv, 0, IV_BYTES);
            System.arraycopy(input, IV_BYTES, encrypted, 0, encrypted.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("MCP 认证头解密失败: " + e.getMessage(), e);
        }
    }
}
