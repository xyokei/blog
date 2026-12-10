package app.liferecord.common.cache;

import app.liferecord.common.config.CacheProperties;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

/**
 * 进程内缓存。键为 {@code <分类>|<scope>|<端点+规范化参数>},不同可见范围的结果互不串用。
 * 含 Signed_URL 的响应不应入缓存,调用方用 {@code cacheable} 谓词排除。
 */
@Component
public class ScopedCache {

    private final Cache<String, Object> cache;

    public ScopedCache(CacheProperties props) {
        this.cache = Caffeine.newBuilder()
                .maximumSize(props.maxSize())
                .expireAfterWrite(props.ttl())
                .build();
    }

    public <T> T get(CacheCategory category, String scope, String key, Supplier<T> loader) {
        return get(category, scope, key, loader, v -> true);
    }

    @SuppressWarnings("unchecked")
    public <T> T get(CacheCategory category, String scope, String key, Supplier<T> loader,
                     Predicate<T> cacheable) {
        String fullKey = category.name() + "|" + scope + "|" + key;
        Object hit = cache.getIfPresent(fullKey);
        if (hit != null) {
            return (T) hit;
        }
        T value = loader.get();
        if (value != null && cacheable.test(value)) {
            cache.put(fullKey, value);
        }
        return value;
    }

    void invalidate(CacheCategory category) {
        String prefix = category.name() + "|";
        cache.asMap().keySet().removeIf(k -> k.startsWith(prefix));
    }
}
