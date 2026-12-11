package app.liferecord.content.query;

import app.liferecord.content.visibility.EntryFilter;
import app.liferecord.core.Cursor;
import app.liferecord.core.TimelineQuery;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class MybatisEntryQueryRepository implements EntryQueryRepository {

    private final EntryQueryMapper mapper;

    public MybatisEntryQueryRepository(EntryQueryMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public Optional<EntryRow> findBySlug(EntryFilter filter, String slug) {
        return Optional.ofNullable(mapper.findBySlug(filter, slug));
    }

    @Override
    public List<EntryRow> timeline(EntryFilter filter, String type, TimelineQuery q) {
        return mapper.timeline(filter, type, upper(q), curT(q), curS(q), q.limit() + 1);
    }

    @Override
    public List<EntryRow> byTag(EntryFilter filter, String tagKey, String type, TimelineQuery q) {
        return mapper.byTag(filter, tagKey, type, upper(q), curT(q), curS(q), q.limit() + 1);
    }

    @Override
    public List<TagCount> tagCounts(EntryFilter filter) {
        return mapper.tagCounts(filter);
    }

    static LocalDateTime utc(Instant i) {
        return LocalDateTime.ofInstant(i, ZoneOffset.UTC);
    }

    static LocalDateTime upper(TimelineQuery q) {
        return q.fromUpperExclusive().map(MybatisEntryQueryRepository::utc).orElse(null);
    }

    static LocalDateTime curT(TimelineQuery q) {
        return q.cursor().map(Cursor::occurredAt).map(MybatisEntryQueryRepository::utc).orElse(null);
    }

    static String curS(TimelineQuery q) {
        return q.cursor().map(c -> c.slug().value()).orElse(null);
    }
}
