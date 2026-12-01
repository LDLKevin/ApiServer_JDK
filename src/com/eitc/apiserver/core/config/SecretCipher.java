package com.eitc.apiserver.core.config;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Encrypts secrets stored in {@code .env} as {@code ENC(<Base64(IV + ciphertext + tag)>)}
 * with AES-256-GCM and a fixed key compiled into the program (see ADR 0006).
 *
 * <p>Only keys ending in {@value #SECRET_KEY_SUFFIX} are secrets. Plain values are still
 * accepted on read so an old {@code .env} keeps working; the GUI encrypts them on save.
 *
 * <p>Changing {@link #KEY} makes every existing {@code ENC(...)} value unreadable:
 * passwords must then be re-entered in the GUI settings tab on every machine.
 */
public final class SecretCipher {

    public static final String SECRET_KEY_SUFFIX = "_PASSWORD";

    private static final String PREFIX = "ENC(";
    private static final String SUFFIX = ")";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private static final byte[] KEY = {
        (byte) 0x08, (byte) 0xC8, (byte) 0x59, (byte) 0x71, (byte) 0xB8, (byte) 0x5A, (byte) 0xDE, (byte) 0xF1,
        (byte) 0x39, (byte) 0xB6, (byte) 0x2C, (byte) 0x1B, (byte) 0xDD, (byte) 0x7A, (byte) 0x5A, (byte) 0xF4,
        (byte) 0x81, (byte) 0x51, (byte) 0xE0, (byte) 0x40, (byte) 0x0E, (byte) 0x8A, (byte) 0x2D, (byte) 0xCF,
        (byte) 0x87, (byte) 0xED, (byte) 0x7F, (byte) 0xAB, (byte) 0x5C, (byte) 0xC3, (byte) 0xE9, (byte) 0x22,
    };

    private SecretCipher() {
    }

    /** Whether the {@code .env} key holds a secret, i.e. ends in {@value #SECRET_KEY_SUFFIX}. */
    public static boolean isSecretKey(String key) {
        return key != null && key.endsWith(SECRET_KEY_SUFFIX);
    }

    /** Whether {@code value} is in {@code ENC(...)} form. */
    public static boolean isEncrypted(String value) {
        return value != null && value.startsWith(PREFIX) && value.endsWith(SUFFIX);
    }

    /** {@code ENC(...)} for {@code plain}; a fresh random IV each call, so output differs every time. */
    public static String encrypt(String plain) {
        byte[] iv = new byte[IV_BYTES];
        RANDOM.nextBytes(iv);
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(KEY, "AES"),
                    new GCMParameterSpec(TAG_BITS, iv));
            byte[] sealed = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = ByteBuffer.allocate(iv.length + sealed.length).put(iv).put(sealed).array();
            return PREFIX + Base64.getEncoder().encodeToString(out) + SUFFIX;
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("無法加密", exception);
        }
    }

    /**
     * The plain text of {@code value}: decrypted when it is {@code ENC(...)}, returned as-is
     * otherwise. Throws {@link IllegalStateException} when it cannot be decrypted.
     */
    public static String reveal(String value) {
        if (!isEncrypted(value)) {
            return value;
        }
        String body = value.substring(PREFIX.length(), value.length() - SUFFIX.length());
        try {
            byte[] in = Base64.getDecoder().decode(body);
            if (in.length <= IV_BYTES) {
                throw new IllegalArgumentException("too short");
            }
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(KEY, "AES"),
                    new GCMParameterSpec(TAG_BITS, in, 0, IV_BYTES));
            byte[] plain = cipher.doFinal(in, IV_BYTES, in.length - IV_BYTES);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException exception) {
            throw new IllegalStateException("無法解密（可能是內容被修改，或是用不同版本程式的金鑰加密）",
                    exception);
        }
    }
}
