package app.liferecord.content.query;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/** entries 表的一行(只读视图)。时间均为 UTC。 */
public record EntryRow(
        Long id,
        String slug,
        String entryType,
        LocalDateTime occurredAt,
        String datePrecision,
        String status,
        String visibility,
        String originalLanguage,
        String demoUrl,
        String coverMediaId,
        LocalDateTime createdAt,
        LocalDateTime publishedAt,
        LocalDateTime updatedAt) {

    public Instant occurredAtInstant() {
        return occurredAt.toInstant(ZoneOffset.UTC);
    }
}
