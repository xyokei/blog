package app.liferecord.common.cache;

/** 缓存分类。写入成功后按分类整类失效。 */
public enum CacheCategory {
    ENTRY,
    TIMELINE,
    TAG_COUNTS
}
