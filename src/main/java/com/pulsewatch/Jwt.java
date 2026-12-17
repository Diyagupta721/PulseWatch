package com.pulsewatch;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import org.slf4j.LoggerFactory;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class Jwt {
    private final byte[] key;

    public Jwt(@Value("${pulsewatch.jwt-secret:}") String secret) {
        if (secret == null || secret.isBlank()) {
            byte[] random = new byte[48];
            new SecureRandom().nextBytes(random);
            this.key = random;
            LoggerFactory.getLogger(Jwt.class).warn("JWT_SECRET is not set. A random secret is used, so everyone is signed out when the server restarts. Set JWT_SECRET (32+ characters) for production.");
        } else if (secret.length() < 32) {
            throw new IllegalStateException("JWT_SECRET must be at least 32 characters long");
        } else {
            this.key = secret.getBytes(StandardCharsets.UTF_8);
        }
    }

    private static String b64(byte[] b) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private String mac(String data) {
        try {
            Mac m = Mac.getInstance("HmacSHA256");
            m.init(new SecretKeySpec(key, "HmacSHA256"));
            return b64(m.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    public String sign(long uid) {
        String h = b64("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String p = b64(("{\"sub\":\"" + uid + "\",\"exp\":" + (Instant.now().getEpochSecond() + 7 * 86400) + "}")
                .getBytes(StandardCharsets.UTF_8));
        return h + "." + p + "." + mac(h + "." + p);
    }

    public Long verify(String token) {
        try {
            String[] a = token.split("\\.");
            if (a.length != 3) return null;
            if (!MessageDigest.isEqual(mac(a[0] + "." + a[1]).getBytes(StandardCharsets.UTF_8),
                    a[2].getBytes(StandardCharsets.UTF_8))) return null;
            String p = new String(Base64.getUrlDecoder().decode(a[1]), StandardCharsets.UTF_8);
            Matcher m = Pattern.compile("\"sub\":\"(\\d+)\",\"exp\":(\\d+)").matcher(p);
            if (!m.find() || Long.parseLong(m.group(2)) < Instant.now().getEpochSecond()) return null;
            return Long.parseLong(m.group(1));
        } catch (Exception e) { return null; }
    }
}
