package app.liferecord.feed;

import app.liferecord.common.cache.CacheCategory;
import app.liferecord.common.cache.ScopedCache;
import app.liferecord.common.config.SiteProperties;
import app.liferecord.content.query.EntryPage;
import app.liferecord.content.query.EntryQueryRepository;
import app.liferecord.content.query.EntryRow;
import app.liferecord.content.visibility.EntryFilter;
import app.liferecord.content.visibility.VisibilityPolicy;
import app.liferecord.content.write.EntryTranslationEntity;
import app.liferecord.content.write.EntryTranslationMapper;
import app.liferecord.core.Language;
import app.liferecord.core.TimelineQuery;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * RSS 与 sitemap。固定使用 visitorFilter(),与请求是否带凭据无关,因此只含 public 且 published 的 Entry,
 * 也不会出现任何私有媒体地址。绝对地址只取自 site.base-url。每个输出使用单一缓存键。
 */
@Service
public class FeedService {

    private static final int RSS_ITEMS = 50;
    private static final int PAGE = 50;
    private static final int MAX_ENTRIES = 10_000;
    private static final String VISITOR_SCOPE = "VISITOR";

    private final EntryQueryRepository repository;
    private final EntryTranslationMapper translations;
    private final VisibilityPolicy policy;
    private final SiteProperties site;
    private final ScopedCache cache;

    public FeedService(EntryQueryRepository repository, EntryTranslationMapper translations,
                       VisibilityPolicy policy, SiteProperties site, ScopedCache cache) {
        this.repository = repository;
        this.translations = translations;
        this.policy = policy;
        this.site = site;
        this.cache = cache;
    }

    public String rss(Language lang) {
        return cache.get(CacheCategory.TIMELINE, VISITOR_SCOPE, "rss:" + lang.code(), () -> buildRss(lang));
    }

    public String sitemap() {
        return cache.get(CacheCategory.TIMELINE, VISITOR_SCOPE, "sitemap", this::buildSitemap);
    }

    private String buildRss(Language lang) {
        EntryFilter filter = policy.visitorFilter();
        List<EntryRow> rows = repository.timeline(filter, null,
                new TimelineQuery(Optional.empty(), RSS_ITEMS, Optional.empty()));
        List<EntryRow> items = rows.subList(0, Math.min(rows.size(), RSS_ITEMS));
        Map<Long, Map<String, EntryTranslationEntity>> tr = translationsOf(items);
        String base = baseUrl();

        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<rss version=\"2.0\" xmlns:atom=\"http://www.w3.org/2005/Atom\">\n<channel>\n");
        sb.append("<title>").append(XmlText.escape(site.title())).append("</title>\n");
        sb.append("<link>").append(XmlText.escape(base + "/" + lang.code() + "/")).append("</link>\n");
        sb.append("<description>").append(XmlText.escape(site.description())).append("</description>\n");
        sb.append("<language>").append(lang.code()).append("</language>\n");
        sb.append("<atom:link href=\"").append(XmlText.escape(base + "/rss.xml?lang=" + lang.code()))
                .append("\" rel=\"self\" type=\"application/rss+xml\"/>\n");
        for (EntryRow row : items) {
            Map<String, EntryTranslationEntity> byLang = tr.getOrDefault(row.id(), Map.of());
            EntryTranslationEntity t = byLang.getOrDefault(lang.code(), byLang.get(Language.ORIGINAL.code()));
            String link = base + "/" + lang.code() + "/posts/" + row.slug();
            sb.append("<item>\n");
            sb.append("<title>").append(XmlText.escape(t == null ? row.slug() : t.title)).append("</title>\n");
            sb.append("<link>").append(XmlText.escape(link)).append("</link>\n");
            sb.append("<guid isPermaLink=\"true\">").append(XmlText.escape(link)).append("</guid>\n");
            sb.append("<pubDate>").append(DateTimeFormatter.RFC_1123_DATE_TIME
                    .format(ZonedDateTime.ofInstant(row.occurredAtInstant(), ZoneOffset.UTC))).append("</pubDate>\n");
            if (t != null && t.summary != null && !t.summary.isBlank()) {
                sb.append("<description>").append(XmlText.escape(t.summary)).append("</description>\n");
            }
            sb.append("</item>\n");
        }
        sb.append("</channel>\n</rss>\n");
        return sb.toString();
    }

    private String buildSitemap() {
        EntryFilter filter = policy.visitorFilter();
        List<EntryRow> all = new ArrayList<>();
        Optional<app.liferecord.core.Cursor> cursor = Optional.empty();
        while (all.size() < MAX_ENTRIES) {
            EntryPage page = EntryPage.of(
                    repository.timeline(filter, null, new TimelineQuery(Optional.empty(), PAGE, cursor)), PAGE);
            all.addAll(page.items());
            if (page.next().isEmpty()) {
                break;
            }
            cursor = page.next();
        }
        Map<Long, Map<String, EntryTranslationEntity>> tr = translationsOf(all);
        String base = baseUrl();

        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\" ")
                .append("xmlns:xhtml=\"http://www.w3.org/1999/xhtml\">\n");
        for (Language lang : Language.values()) {
            sb.append("<url><loc>").append(XmlText.escape(base + "/" + lang.code() + "/")).append("</loc></url>\n");
        }
        for (EntryRow row : all) {
            List<Language> available = new ArrayList<>();
            Map<String, EntryTranslationEntity> byLang = tr.getOrDefault(row.id(), Map.of());
            for (Language l : Language.values()) {
                if (byLang.containsKey(l.code())) {
                    available.add(l);
                }
            }
            String lastmod = row.updatedAt().toLocalDate().toString();
            for (Language l : available) {
                sb.append("<url>\n<loc>").append(XmlText.escape(url(base, l, row.slug()))).append("</loc>\n");
                sb.append("<lastmod>").append(lastmod).append("</lastmod>\n");
                for (Language alt : available) {
                    sb.append("<xhtml:link rel=\"alternate\" hreflang=\"").append(alt.code()).append("\" href=\"")
                            .append(XmlText.escape(url(base, alt, row.slug()))).append("\"/>\n");
                }
                sb.append("</url>\n");
            }
        }
        sb.append("</urlset>\n");
        return sb.toString();
    }

    private Map<Long, Map<String, EntryTranslationEntity>> translationsOf(List<EntryRow> rows) {
        if (rows.isEmpty()) {
            return Map.of();
        }
        Map<Long, Map<String, EntryTranslationEntity>> out = new HashMap<>();
        for (EntryTranslationEntity t : translations.selectList(new QueryWrapper<EntryTranslationEntity>()
                .select("entry_id", "lang", "title", "summary")
                .in("entry_id", rows.stream().map(EntryRow::id).toList()))) {
            out.computeIfAbsent(t.entryId, k -> new HashMap<>()).put(t.lang, t);
        }
        return out;
    }

    private static String url(String base, Language lang, String slug) {
        return base + "/" + lang.code() + "/posts/" + slug;
    }

    private String baseUrl() {
        String b = site.baseUrl().strip();
        return b.endsWith("/") ? b.substring(0, b.length() - 1) : b;
    }
}
