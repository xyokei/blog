package app.liferecord.search;

import app.liferecord.content.query.EntryRow;
import app.liferecord.content.visibility.EntryFilter;
import app.liferecord.core.Cursor;
import app.liferecord.core.TimelineQuery;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.stereotype.Repository;

/** 默认实现:对 zh 版本做 {@code LIKE}。个人站点数据量下可以接受全表扫描。 */
@Repository
public class LikeSearchRepository implements SearchRepository {

    private final SearchMapper mapper;

    public LikeSearchRepository(SearchMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public List<EntryRow> search(EntryFilter filter, String keywordZh, TimelineQuery q) {
        return mapper.search(filter, likePattern(keywordZh),
                q.fromUpperExclusive().map(LikeSearchRepository::utc).orElse(null),
                q.cursor().map(Cursor::occurredAt).map(LikeSearchRepository::utc).orElse(null),
                q.cursor().map(c -> c.slug().value()).orElse(null),
                q.limit() + 1);
    }

    /** 转义 {@code \ % _} 后再包上 {@code %…%}。 */
    static String likePattern(String keyword) {
        String escaped = keyword.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }

    private static LocalDateTime utc(Instant i) {
        return LocalDateTime.ofInstant(i, ZoneOffset.UTC);
    }
}
