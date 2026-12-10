package app.liferecord.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("ratelimit")
public record RateLimitProperties(@DefaultValue("10") int loginPerMinute) {
}
