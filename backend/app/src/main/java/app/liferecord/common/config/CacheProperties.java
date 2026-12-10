package app.liferecord.common.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("cache")
public record CacheProperties(@DefaultValue("1000") long maxSize, @DefaultValue("5m") Duration ttl) {
}
