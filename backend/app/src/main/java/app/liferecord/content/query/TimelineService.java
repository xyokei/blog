package app.liferecord.content.query;

import app.liferecord.auth.Principal;
import app.liferecord.auth.Principals;
import app.liferecord.common.ValidationException;
import app.liferecord.common.cache.CacheCategory;
import app.liferecord.common.cache.ScopedCache;
import app.liferecord.common.config.TimelineProperties;
import app.liferecord.common.web.Params;
import app.liferecord.content.visibility.EntryFilter;
import app.liferecord.content.visibility.VisibilityPolicy;
import app.liferecord.core.CursorCodec;
import app.liferecord.core.EntryType;
import app.liferecord.core.Language;
import app.liferecord.core.TagKey;
import app.liferecord.core.TimelineQuery;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Timeline 与列表(含按类型、按 Tag 筛选)。所有读取都带 EntryFilter,并按 scope 缓存。 */
@Service
public class TimelineService {

    private final EntryQueryRepository repository;
    private final EntryViewService views;
    private final VisibilityPolicy policy;
    private final ScopedCache cache;
    private final TimelineQuery.Limits limits;

    public TimelineService(EntryQueryRepository repository, EntryViewService views, VisibilityPolicy policy,
                           ScopedCache cache, TimelineProperties props) {
        this.repository = repository;
        this.views = views;
        this.policy = policy;
        this.cache = cache;
        this.limits = new TimelineQuery.Limits(props.defaultLimit(), props.maxLimit());
    }

    public TimelineQuery.Limits limits() {
        return limits;
    }

    public PageResponse<EntrySummary> timeline(Principal principal, String lang, String from, String cursor,
                                               String limit) {
        Language language = Params.lang(lang);
        TimelineQuery q = Params.timeline(from, limit, cursor, limits);
        return load(principal, language, null, null, q, "timeline");
    }

    /** 列表:可按类型和 Tag 筛选。未知或格式非法的 Tag 返回空列表而不是错误。 */
    public PageResponse<EntrySummary> list(Principal principal, String lang, String type, String tag,
                                           String cursor, String limit) {
        Language language = Params.lang(lang);
        TimelineQuery q = Params.timeline(null, limit, cursor, limits);
        if (type != null && EntryType.fromValue(type).isEmpty()) {
            throw new ValidationException("type", "must be one of article, note, gallery, milestone, demo");
        }
        if (tag != null && TagKey.parse(tag) instanceof app.liferecord.core.Result.Err<TagKey>) {
            return new PageResponse<>(List.of(), null);
        }
        return load(principal, language, type, tag, q, "list");
    }

    private PageResponse<EntrySummary> load(Principal principal, Language lang, String type, String tag,
                                            TimelineQuery q, String endpoint) {
        EntryFilter filter = policy.filterFor(principal);
        boolean maySign = Principals.canSignPrivateMedia(principal);
        String key = endpoint + "?lang=" + lang.code() + "&type=" + type + "&tag=" + tag
                + "&from=" + q.fromUpperExclusive().map(Object::toString).orElse("")
                + "&cursor=" + q.cursor().map(c -> CursorCodec.encode(c)).orElse("")
                + "&limit=" + q.limit();
        // 含 Signed_URL 的结果不入缓存
        return cache.get(CacheCategory.TIMELINE, filter.scope().name(), key, () -> {
            List<EntryRow> rows = tag == null
                    ? repository.timeline(filter, type, q)
                    : repository.byTag(filter, tag, type, q);
            EntryPage page = EntryPage.of(rows, q.limit());
            List<EntrySummary> items = views.summaries(page.items(), lang, maySign);
            Optional<String> next = page.next().map(CursorCodec::encode);
            return new PageResponse<>(items, next.orElse(null));
        }, r -> !r.hasSignedUrl());
    }
}
