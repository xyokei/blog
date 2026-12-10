package app.liferecord.common.config;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.springframework.core.env.Environment;

/**
 * 启动前校验必需的环境变量。失败时异常信息只列出变量名和规则,不包含任何取值。
 * 不存在默认密码或默认密钥:变量缺失即启动失败(Req 27.14)。
 */
public final class ConfigurationGuard {

    private static final Pattern SHA256_HEX = Pattern.compile("^[0-9a-fA-F]{64}$");

    private record Rule(String envName, String propertyKey, Function<String, String> check) {
    }

    private final Environment env;

    public ConfigurationGuard(Environment env) {
        this.env = env;
    }

    /** @throws IllegalStateException 存在缺失或不合法的变量时 */
    public void check() {
        List<String> problems = new ArrayList<>();
        for (Rule r : rules()) {
            String value = env.getProperty(r.propertyKey());
            if (value == null || value.isBlank()) {
                problems.add(r.envName());
                continue;
            }
            String reason = r.check().apply(value);
            if (reason != null) {
                problems.add(r.envName() + " (" + reason + ")");
            }
        }
        if (!problems.isEmpty()) {
            throw new IllegalStateException("Missing or invalid configuration: " + String.join(", ", problems));
        }
    }

    private static List<Rule> rules() {
        Function<String, String> any = v -> null;
        return List.of(
                new Rule("SITE_BASE_URL", "site.base-url", v -> absoluteHttpUrl(v, false)),
                new Rule("JWT_SECRET", "jwt.secret",
                        v -> v.getBytes(StandardCharsets.UTF_8).length >= 32 ? null : "must be at least 32 bytes"),
                new Rule("PUBLISH_TOKEN_SHA256", "publish-token.sha256", ConfigurationGuard::sha256List),
                new Rule("MEDIA_PUBLIC_DOMAIN", "media.public-domain", v -> absoluteHttpUrl(v, true)),
                new Rule("MEDIA_PRIVATE_DOMAIN", "media.private-domain", v -> absoluteHttpUrl(v, true)),
                new Rule("OSS_SIGNER_ENDPOINT", "oss.signer.endpoint", any),
                new Rule("OSS_SIGNER_ACCESS_KEY_ID", "oss.signer.access-key-id", any),
                new Rule("OSS_SIGNER_ACCESS_KEY_SECRET", "oss.signer.access-key-secret", any),
                new Rule("OSS_SIGNER_BUCKET", "oss.signer.bucket", any),
                new Rule("MYSQL_DATABASE", "MYSQL_DATABASE", any),
                new Rule("MYSQL_USER", "MYSQL_USER", any),
                new Rule("MYSQL_PASSWORD", "MYSQL_PASSWORD", any));
    }

    private static String absoluteHttpUrl(String v, boolean noTrailingSlash) {
        try {
            URI uri = new URI(v.trim());
            String scheme = uri.getScheme();
            boolean ok = scheme != null && (scheme.equals("http") || scheme.equals("https")) && uri.getHost() != null;
            if (!ok) {
                return "must be an absolute http(s) URL";
            }
            if (noTrailingSlash && v.trim().endsWith("/")) {
                return "must not end with '/'";
            }
            return null;
        } catch (URISyntaxException e) {
            return "must be an absolute http(s) URL";
        }
    }

    private static String sha256List(String v) {
        for (String part : v.split(",")) {
            if (!SHA256_HEX.matcher(part.trim()).matches()) {
                return "each entry must be 64 hex characters";
            }
        }
        return null;
    }
}
