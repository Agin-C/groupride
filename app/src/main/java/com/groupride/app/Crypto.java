package com.groupride.app;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * The trip code is both the channel name and the encryption key.
 * Everything sent to the public relay is AES-256-GCM encrypted, so the relay
 * (and anyone else listening on it) only sees random bytes.
 */
final class Crypto {
    private static final String ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
    private final SecretKeySpec key;
    private final SecureRandom rnd = new SecureRandom();
    final String room;

    Crypto(String code) {
        String c = normalize(code);
        key = new SecretKeySpec(sha256("groupride-key-v1|" + c), "AES");
        room = hex(sha256("groupride-room-v1|" + c)).substring(0, 24);
    }

    private Crypto(byte[] keyBytes, String room) {
        this.key = new SecretKeySpec(keyBytes, "AES");
        this.room = room;
    }

    /**
     * Read-only "watch code" for family viewers: derived one-way from the trip code, so someone
     * holding it can follow the ride but can't derive the trip code (and so can't join or send).
     */
    static String watchCode(String tripCode) {
        return hex(sha256("groupride-watch-v1|" + normalize(tripCode))).substring(0, 20);
    }

    /** Keys for the watch channel. The web viewer derives exactly the same values in JavaScript. */
    static Crypto forWatch(String watchCode) {
        String w = watchCode.toLowerCase(Locale.ROOT);
        return new Crypto(sha256("groupride-watchkey-v1|" + w), hex(sha256("groupride-watchroom-v1|" + w)).substring(0, 24));
    }

    static String normalize(String code) {
        return code == null ? "" : code.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    static String newCode() {
        SecureRandom r = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 8; i++) sb.append(ALPHABET.charAt(r.nextInt(ALPHABET.length())));
        return sb.toString();
    }

    byte[] encrypt(byte[] plain) throws GeneralSecurityException {
        byte[] iv = new byte[12];
        rnd.nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
        byte[] ct = c.doFinal(plain);
        byte[] out = new byte[12 + ct.length];
        System.arraycopy(iv, 0, out, 0, 12);
        System.arraycopy(ct, 0, out, 12, ct.length);
        return out;
    }

    byte[] decrypt(byte[] data) throws GeneralSecurityException {
        if (data == null || data.length < 12 + 16) throw new GeneralSecurityException("short");
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, data, 0, 12));
        return c.doFinal(data, 12, data.length - 12);
    }

    static byte[] sha256(String s) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format(Locale.ROOT, "%02x", x));
        return sb.toString();
    }
}
