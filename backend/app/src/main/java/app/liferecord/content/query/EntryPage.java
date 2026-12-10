package app.liferecord.content.query;

import app.liferecord.core.Cursor;
import app.liferecord.core.Slug;
import java.util.List;
import java.util.Optional;

/** 一页结果。{@code next} 为空表示没有更多数据。 */
public record EntryPage(List<EntryRow> items, Optional<Cursor> next) {

    /**
     * 把按 {@code limit + 1} 取回的行切成一页:多出的一行只用来判断是否还有下一页,
     * 下一页游标取自第 {@code limit} 行。
     */
    public static EntryPage of(List<EntryRow> rows, int limit) {
        if (rows.size() <= limit) {
            return new EntryPage(List.copyOf(rows), Optional.empty());
        }
        List<EntryRow> items = List.copyOf(rows.subList(0, limit));
        EntryRow last = items.get(limit - 1);
        return new EntryPage(items, Optional.of(new Cursor(last.occurredAtInstant(), new Slug(last.slug()))));
    }
}
