package app.liferecord.auth;

import app.liferecord.common.config.PublishTokenProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 校验 Publish_Token:前缀 {@code lrs_},只与配置中的 SHA-256 列表比较(支持轮换),常量时间比较。
 * 令牌范围固定为 content:write 与 media:read。
 */
@Component
public class PublishTokenVerifier {

    public static final String PREFIX = "lrs_";
    public static final String SCOPE_CONTENT_WRITE = "content:write";
    public static final String SCOPE_MEDIA_READ = "media:read";

    private final List<byte[]> allowedHashes;

    public PublishTokenVerifier(PublishTokenProperties props) {
        this.allowedHashes = props.sha256().stream()
                .map(h -> h.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII))
                .toList();
    }

    public Optional<Principal.PublishClient> verify(String token) {
        if (token == null || !token.startsWith(PREFIX)) {
            return Optional.empty();
        }
        byte[] actual = sha256Hex(token).getBytes(StandardCharsets.US_ASCII);
        boolean match = false;
        for (byte[] allowed : allowedHashes) {
            // 不短路:每个候选都比较一遍
            match |= MessageDigest.isEqual(allowed, actual);
        }
        return match
                ? Optional.of(new Principal.PublishClient(Set.of(SCOPE_CONTENT_WRITE, SCOPE_MEDIA_READ)))
                : Optional.empty();
    }

    private static String sha256Hex(String s) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
