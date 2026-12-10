package app.liferecord.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** {@code putBodyBytes} 不得大于 Nginx 的 {@code client_max_body_size}(5m)。 */
@ConfigurationProperties("limits")
public record LimitsProperties(@DefaultValue("2097152") long putBodyBytes) {
}
