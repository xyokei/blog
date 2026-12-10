package app.liferecord.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("user")
public record UserProperties(@DefaultValue("12") int minPasswordLength) {
}
