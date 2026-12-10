package app.liferecord.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("timeline")
public record TimelineProperties(@DefaultValue("20") int defaultLimit, @DefaultValue("50") int maxLimit) {
}
