package app.liferecord.content.query;

import app.liferecord.auth.Principal;
import app.liferecord.auth.Principals;
import app.liferecord.common.NotFoundException;
import app.liferecord.common.cache.CacheCategory;
import app.liferecord.common.cache.ScopedCache;
import app.liferecord.common.web.Params;
import app.liferecord.content.visibility.EntryAccessView;
import app.liferecord.content.visibility.EntryFilter;
import app.liferecord.content.visibility.VisibilityPolicy;
import app.liferecord.core.EntryStatus;
import app.liferecord.core.Language;
import org.springframework.stereotype.Service;

/** Entry 详情。查询已带 EntryFilter,再用 canView 复核一次;不可见一律抛出统一的 NotFound。 */
@Service
public class EntryService {

    private final EntryQueryRepository repository;
    private final EntryViewService views;
    private final VisibilityPolicy policy;
    private final ScopedCache cache;

    public EntryService(EntryQueryRepository repository, EntryViewService views, VisibilityPolicy policy,
                        ScopedCache cache) {
        this.repository = repository;
        this.views = views;
        this.policy = policy;
        this.cache = cache;
    }

    public EntryDetail detail(Principal principal, String slug, String lang) {
        Language language = Params.lang(lang);
        EntryFilter filter = policy.filterFor(principal);
        boolean maySign = Principals.canSignPrivateMedia(principal);
        String key = "detail?slug=" + slug + "&lang=" + language.code();
        EntryDetail detail = cache.get(CacheCategory.ENTRY, filter.scope().name(), key, () -> {
            EntryRow row = repository.findBySlug(filter, slug)
                    .orElseThrow(() -> new NotFoundException("entry not found or not visible"));
            boolean visible = policy.canView(principal,
                    new EntryAccessView(EntryStatus.parse(row.status()).orElse(EntryStatus.DRAFT), row.visibility()));
            if (!visible) {
                throw new NotFoundException("entry hidden: " + row.visibility() + "/" + row.status());
            }
            return views.detail(row, language, maySign);
        }, d -> !d.hasSignedUrl());
        return detail;
    }
}
