package app.liferecord.common.cache;

import org.springframework.stereotype.Component;

/** 供写服务调用:PUT(非 no-op)和 DELETE 成功后失效 Entry、Timeline、Tag 计数三类缓存。 */
@Component
public class CacheInvalidator {

    private final ScopedCache cache;

    public CacheInvalidator(ScopedCache cache) {
        this.cache = cache;
    }

    public void invalidateContent() {
        for (CacheCategory c : CacheCategory.values()) {
            cache.invalidate(c);
        }
    }

    public void invalidate(CacheCategory category) {
        cache.invalidate(category);
    }
}
