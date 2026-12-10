package app.liferecord.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 站点基础配置。{@code baseUrl} 用于 RSS、sitemap、OG 的绝对地址,不使用 Host 或 X-Forwarded-* 头。
 * {@code https} 缺省为 false:此时登录与 members 内容保持关闭(Req 4.1)。
 */
@ConfigurationProperties("site")
public record SiteProperties(
        String baseUrl,
        @DefaultValue("false") boolean https,
        @DefaultValue("172.28.0.0/24") String trustedProxyCidr) {
}
