package app.liferecord.content.query;

import app.liferecord.content.visibility.EntryFilter;
import app.liferecord.core.TimelineQuery;
import java.util.List;
import java.util.Optional;

/** 只读查询。所有方法都必须带 {@link EntryFilter},调用方无法绕过可见性判定。 */
public interface EntryQueryRepository {

    Optional<EntryRow> findBySlug(EntryFilter filter, String slug);

    /**
     * 返回至多 {@code q.limit() + 1} 行,交给 {@link EntryPage#of} 切页。
     * {@code type} 为 null 表示不按类型过滤。
     */
    List<EntryRow> timeline(EntryFilter filter, String type, TimelineQuery q);

    List<EntryRow> byTag(EntryFilter filter, String tagKey, String type, TimelineQuery q);

    /** 只统计该范围可见且已发布的 Entry;计数为 0 的 Tag 不返回。 */
    List<TagCount> tagCounts(EntryFilter filter);
}
