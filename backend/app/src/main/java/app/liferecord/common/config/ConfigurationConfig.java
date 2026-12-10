package app.liferecord.common.config;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({
        SiteProperties.class, JwtProperties.class, PublishTokenProperties.class, MediaProperties.class,
        OssProperties.class, RateLimitProperties.class, CacheProperties.class, LimitsProperties.class,
        TimelineProperties.class, UserProperties.class})
public class ConfigurationConfig {

    /** BeanFactoryPostProcessor 在数据源、Flyway 等 Bean 创建之前运行,缺少变量时尽早失败。 */
    @Bean
    static BeanFactoryPostProcessor configurationGuard(Environment environment) {
        return beanFactory -> new ConfigurationGuard(environment).check();
    }
}
