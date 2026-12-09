package com.together.app.utils;

import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

public final class Privacy {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String PREFIX = "aes1:";
    private static final String PLAIN = "plain1:";

    private Privacy() { }

    private static byte[] derive(String secret, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(secret.toCharArray(), salt, 210000, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).getEncoded();
        } finally { spec.clearPassword(); }
    }

    private static byte[] random(int length) {
        byte[] bytes = new byte[length];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    public static byte[] roomKey(String passphrase, String room) throws Exception {
        return derive(passphrase, ("Together text " + room).getBytes(StandardCharsets.UTF_8));
    }

    public static String seal(String body, byte[] key) throws Exception {
        byte[] nonce = random(12);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        return PREFIX + encode(nonce) + ":" + encode(cipher.doFinal(body.getBytes(StandardCharsets.UTF_8)));
    }

    public static String open(String body, byte[] key) {
        if (body.startsWith(PLAIN)) return body.substring(PLAIN.length());
        if (!body.startsWith(PREFIX)) return body;
        if (key == null) return "🔒 Encrypted message";
        try {
            String[] parts = body.split(":", 3);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, decode(parts[1])));
            return new String(cipher.doFinal(decode(parts[2])), StandardCharsets.UTF_8);
        } catch (Exception failure) { return "🔒 Unable to decrypt"; }
    }

    public static String plain(String body) {
        return body.startsWith(PREFIX) || body.startsWith(PLAIN) ? PLAIN + body : body;
    }

    public static String savePin(String pin) throws Exception {
        byte[] salt = random(16);
        return encode(salt) + ":" + encode(derive(pin, salt));
    }

    public static boolean checkPin(String pin, String record) throws Exception {
        String[] parts = record.split(":", 2);
        return MessageDigest.isEqual(derive(pin, decode(parts[0])), decode(parts[1]));
    }

    private static String encode(byte[] value) { return Base64.encodeToString(value, Base64.NO_WRAP); }
    private static byte[] decode(String value) { return Base64.decode(value, Base64.NO_WRAP); }
}
