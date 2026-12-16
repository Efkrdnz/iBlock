package io.github.efkrdnz.blocksocial;

import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** Version 1 of the in-game page lock. Only the setting client sends a verifier. */
public final class PageKey {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final HexFormat HEX = HexFormat.of();

    private PageKey() {}

    public static String random() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return HEX.formatHex(bytes);
    }

    public static String derive(char[] input, String salt) {
        PBEKeySpec spec = new PBEKeySpec(input, HEX.parseHex(salt), 600_000, 256);
        try {
            return HEX.formatHex(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        } finally {
            spec.clearPassword();
            Arrays.fill(input, (char) 0);
        }
    }

    public static String proof(String verifier, String nonce) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(HEX.parseHex(verifier), "HmacSHA256"));
            return HEX.formatHex(mac.doFinal(HEX.parseHex(nonce)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
