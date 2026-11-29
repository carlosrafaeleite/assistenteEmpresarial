package com.assistente.empresarial.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Criptografia autenticada AES-256-GCM para proteger tokens OAuth (Google Calendar) em repouso no PostgreSQL.
 */
@Service
public class TokenCryptoService {

    private static final Logger log = LoggerFactory.getLogger(TokenCryptoService.class);
    private static final String PREFIX = "v1:";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_LENGTH_BYTES = 12;
    private static final int TAG_LENGTH_BITS = 128;

    private final SecretKey secretKey;
    private final SecureRandom secureRandom = new SecureRandom();

    public TokenCryptoService(
            @Value("${app.security.encryption-key:}") String encryptionKey,
            @Value("${api.security.token.secret:}") String fallbackJwtSecret) {
        String rawSecret = (encryptionKey != null && !encryptionKey.isBlank())
                ? encryptionKey.trim()
                : fallbackJwtSecret;

        if (encryptionKey == null || encryptionKey.isBlank()) {
            log.warn("APP_ENCRYPTION_KEY não configurada explicitamente. Usando derivação de fallback da chave JWT (defina APP_ENCRYPTION_KEY em produção).");
        }

        if (rawSecret == null || rawSecret.isBlank()) {
            throw new IllegalStateException("Nenhuma chave de criptografia configurada (defina APP_ENCRYPTION_KEY).");
        }

        this.secretKey = deriveAes256Key(rawSecret);
    }

    public String encrypt(String plainText) {
        if (plainText == null || plainText.isBlank()) {
            return null;
        }
        try {
            byte[] iv = new byte[IV_LENGTH_BYTES];
            secureRandom.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            byte[] cipherBytes = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));

            ByteBuffer buffer = ByteBuffer.allocate(iv.length + cipherBytes.length);
            buffer.put(iv);
            buffer.put(cipherBytes);

            return PREFIX + Base64.getEncoder().encodeToString(buffer.array());
        } catch (Exception e) {
            throw new IllegalStateException("Falha ao criptografar token sensível.", e);
        }
    }

    public String decrypt(String encryptedText) {
        if (encryptedText == null || encryptedText.isBlank()) {
            return null;
        }
        if (!encryptedText.startsWith(PREFIX)) {
            throw new IllegalStateException("Formato de token criptografado inválido.");
        }
        try {
            byte[] decoded = Base64.getDecoder().decode(encryptedText.substring(PREFIX.length()));
            if (decoded.length <= IV_LENGTH_BYTES) {
                throw new IllegalStateException("Payload criptografado corrompido.");
            }
            ByteBuffer buffer = ByteBuffer.wrap(decoded);
            byte[] iv = new byte[IV_LENGTH_BYTES];
            buffer.get(iv);
            byte[] cipherBytes = new byte[buffer.remaining()];
            buffer.get(cipherBytes);

            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            byte[] plainBytes = cipher.doFinal(cipherBytes);
            return new String(plainBytes, StandardCharsets.UTF_8);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Falha ao descriptografar token sensível. Verifique APP_ENCRYPTION_KEY.", e);
        }
    }

    private SecretKey deriveAes256Key(String rawSecret) {
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            byte[] keyBytes = sha256.digest(rawSecret.getBytes(StandardCharsets.UTF_8));
            return new SecretKeySpec(keyBytes, "AES");
        } catch (Exception e) {
            throw new IllegalStateException("Erro ao inicializar chave AES-256.", e);
        }
    }
}
