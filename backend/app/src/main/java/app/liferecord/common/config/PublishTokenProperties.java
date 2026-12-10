package app.liferecord.common.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Publish_Token 的 SHA-256 十六进制列表(逗号分隔,支持轮换)。服务器不保存令牌明文。 */
@ConfigurationProperties("publish-token")
public record PublishTokenProperties(List<String> sha256) {

    public PublishTokenProperties {
        sha256 = sha256 == null ? List.of() : List.copyOf(sha256);
    }

    @Override
    public String toString() {
        return "PublishTokenProperties[sha256=****]";
    }
}
