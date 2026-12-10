package app.liferecord.common.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("jwt")
public record JwtProperties(String secret, @DefaultValue("2h") Duration ttl) {

    @Override
    public String toString() {
        return "JwtProperties[secret=****, ttl=" + ttl + "]";
    }
}
