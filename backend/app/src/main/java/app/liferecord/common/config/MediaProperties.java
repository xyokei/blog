package app.liferecord.common.config;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("media")
public record MediaProperties(
        String publicDomain,
        String privateDomain,
        @DefaultValue({"jpg", "jpeg", "png", "webp", "gif", "mp4", "mov", "webm"}) List<String> allowedExtensions,
        @DefaultValue("1h") Duration signedUrlTtl) {
}
