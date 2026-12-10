package app.liferecord.core;

import java.time.Instant;
import java.util.Objects;

/** Timeline 游标:上一页最后一条的 (occurredAt, slug)。 */
public record Cursor(Instant occurredAt, Slug slug) {
    public Cursor {
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(slug, "slug");
    }
}
