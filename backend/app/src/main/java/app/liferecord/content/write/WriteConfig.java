package app.liferecord.content.write;

import app.liferecord.common.config.MediaProperties;
import app.liferecord.core.AllowedExtensions;
import app.liferecord.core.EntryValidator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods = false)
public class WriteConfig {

    @Bean
    EntryValidator entryValidator(MediaProperties media) {
        return new EntryValidator(AllowedExtensions.of(media.allowedExtensions()), 100);
    }

    @Bean
    TransactionTemplate writeTransaction(PlatformTransactionManager txManager) {
        return new TransactionTemplate(txManager);
    }
}
