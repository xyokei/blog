package app.liferecord.search;

import app.liferecord.auth.Principals;
import app.liferecord.auth.PrincipalResolver;
import app.liferecord.common.ValidationException;
import app.liferecord.common.web.Params;
import app.liferecord.content.query.EntryPage;
import app.liferecord.content.query.EntrySummary;
import app.liferecord.content.query.EntryViewService;
import app.liferecord.content.query.PageResponse;
import app.liferecord.content.query.TimelineService;
import app.liferecord.content.visibility.EntryFilter;
import app.liferecord.content.visibility.VisibilityPolicy;
import app.liferecord.core.CursorCodec;
import app.liferecord.core.Language;
import app.liferecord.core.TimelineQuery;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 搜索:关键词只匹配 zh 版本;排序、游标和数量上限与 Timeline 相同;结果不缓存。
 * {@code lang} 只决定返回内容的语言。
 */
@RestController
public class SearchController {

    private static final int MAX_QUERY_LENGTH = 100;

    private final SearchRepository repository;
    private final EntryViewService views;
    private final VisibilityPolicy policy;
    private final PrincipalResolver principals;
    private final TimelineService timeline;

    public SearchController(SearchRepository repository, EntryViewService views, VisibilityPolicy policy,
                            PrincipalResolver principals, TimelineService timeline) {
        this.repository = repository;
        this.views = views;
        this.policy = policy;
        this.principals = principals;
        this.timeline = timeline;
    }

    @GetMapping("/api/search")
    ResponseEntity<PageResponse<EntrySummary>> search(@RequestParam(required = false) String q,
                                                      @RequestParam(required = false) String lang,
                                                      @RequestParam(required = false) String cursor,
                                                      @RequestParam(required = false) String limit) {
        String keyword = q == null ? "" : q.strip();
        if (keyword.isEmpty()) {
            throw new ValidationException("q", "must not be empty");
        }
        if (keyword.length() > MAX_QUERY_LENGTH) {
            throw new ValidationException("q", "must be at most " + MAX_QUERY_LENGTH + " characters");
        }
        Language language = Params.lang(lang);
        TimelineQuery query = Params.timeline(null, limit, cursor, timeline.limits());

        var principal = principals.current();
        EntryFilter filter = policy.filterFor(principal);
        EntryPage page = EntryPage.of(repository.search(filter, keyword, query), query.limit());
        var items = views.summaries(page.items(), language, Principals.canSignPrivateMedia(principal));
        var body = new PageResponse<>(items, page.next().map(CursorCodec::encode).orElse(null));
        return ResponseEntity.ok().header("Vary", "Authorization")
                .cacheControl(CacheControl.noStore().cachePrivate()).body(body);
    }
}
