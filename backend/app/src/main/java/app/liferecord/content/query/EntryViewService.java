package app.liferecord.content.query;

import app.liferecord.content.write.EntryTranslationEntity;
import app.liferecord.content.write.EntryTranslationMapper;
import app.liferecord.core.DatePrecision;
import app.liferecord.core.Language;
import app.liferecord.core.OccurredAt;
import app.liferecord.media.EntryMediaCaptionEntity;
import app.liferecord.media.EntryMediaCaptionMapper;
import app.liferecord.media.EntryMediaEntity;
import app.liferecord.media.EntryMediaMapper;
import app.liferecord.media.MediaEntity;
import app.liferecord.media.MediaMapper;
import app.liferecord.media.MediaUrlResolver;
import app.liferecord.media.ResolvedUrl;
import app.liferecord.tag.EntryTagEntity;
import app.liferecord.tag.EntryTagMapper;
import app.liferecord.tag.TagLabelEntity;
import app.liferecord.tag.TagLabelMapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * 把已经过可见性过滤的 {@link EntryRow} 组装成响应对象:选择语言(缺失时回退原文)、
 * 加载 Tag 与媒体、计算媒体 URL。调用方负责先用 EntryFilter 取行。
 */
@Service
public class EntryViewService {

    private final EntryTranslationMapper translations;
    private final EntryTagMapper entryTags;
    private final TagLabelMapper tagLabels;
    private final EntryMediaMapper entryMedia;
    private final MediaMapper mediaMapper;
    private final EntryMediaCaptionMapper captions;
    private final MediaUrlResolver urls;

    public EntryViewService(EntryTranslationMapper translations, EntryTagMapper entryTags, TagLabelMapper tagLabels,
                            EntryMediaMapper entryMedia, MediaMapper mediaMapper,
                            EntryMediaCaptionMapper captions, MediaUrlResolver urls) {
        this.translations = translations;
        this.entryTags = entryTags;
        this.tagLabels = tagLabels;
        this.entryMedia = entryMedia;
        this.mediaMapper = mediaMapper;
        this.captions = captions;
        this.urls = urls;
    }

    public List<EntrySummary> summaries(List<EntryRow> rows, Language lang, boolean maySign) {
        if (rows.isEmpty()) {
            return List.of();
        }
        List<Long> ids = rows.stream().map(EntryRow::id).toList();
        List<String> langs = List.of(Language.ORIGINAL.code(), lang.code());

        Map<Long, Map<String, EntryTranslationEntity>> tr = groupTranslations(translations.selectList(
                new QueryWrapper<EntryTranslationEntity>().select("entry_id", "lang", "title", "summary")
                        .in("entry_id", ids).in("lang", langs)));
        Map<Long, List<String>> tagKeys = tagKeysOf(ids);
        Map<String, Map<String, String>> labels = labelsOf(tagKeys.values());

        // 封面优先;没有封面时用 demo 截图
        Map<Long, EntryMediaEntity> coverLinks = new HashMap<>();
        for (EntryMediaEntity l : entryMedia.selectList(new QueryWrapper<EntryMediaEntity>()
                .in("entry_id", ids).in("role", List.of("cover", "screenshot")).orderByAsc("position"))) {
            EntryMediaEntity current = coverLinks.get(l.entryId);
            if (current == null || ("cover".equals(l.role) && !"cover".equals(current.role))) {
                coverLinks.put(l.entryId, l);
            }
        }
        Map<String, MediaEntity> media = mediaById(coverLinks.values().stream().map(l -> l.mediaId).toList());

        List<EntrySummary> out = new ArrayList<>();
        for (EntryRow row : rows) {
            Picked p = pick(tr.get(row.id()), lang);
            MediaView cover = null;
            EntryMediaEntity link = coverLinks.get(row.id());
            if (link != null && media.get(link.mediaId) != null) {
                cover = mediaView(media.get(link.mediaId), link.role, null, maySign).orElse(null);
            }
            out.add(new EntrySummary(row.slug(), row.entryType(), formatOccurredAt(row), row.datePrecision(),
                    row.status(), row.visibility(), p.lang, p.fallback, p.title(row.slug()), p.summary(),
                    tagViews(tagKeys.get(row.id()), labels, lang), cover, row.demoUrl()));
        }
        return out;
    }

    public EntryDetail detail(EntryRow row, Language lang, boolean maySign) {
        List<EntryTranslationEntity> all = translations.selectList(
                new QueryWrapper<EntryTranslationEntity>().eq("entry_id", row.id()));
        Map<String, EntryTranslationEntity> byLang = all.stream()
                .collect(Collectors.toMap(t -> t.lang, t -> t));
        Picked p = pick(byLang, lang);
        List<String> available = all.stream().map(t -> t.lang).sorted().toList();

        Map<Long, List<String>> tagKeys = tagKeysOf(List.of(row.id()));
        Map<String, Map<String, String>> labels = labelsOf(tagKeys.values());

        List<EntryMediaEntity> links = entryMedia.selectList(new QueryWrapper<EntryMediaEntity>()
                .eq("entry_id", row.id()).orderByAsc("position"));
        Map<String, MediaEntity> media = mediaById(links.stream().map(l -> l.mediaId).toList());
        Map<String, Map<String, String>> caps = new HashMap<>();
        for (EntryMediaCaptionEntity c : captions.selectList(
                new QueryWrapper<EntryMediaCaptionEntity>().eq("entry_id", row.id()))) {
            caps.computeIfAbsent(c.mediaId, k -> new HashMap<>()).put(c.lang, c.caption);
        }

        List<MediaView> views = new ArrayList<>();
        MediaView cover = null;
        MediaView screenshot = null;
        for (EntryMediaEntity l : links) {
            MediaEntity m = media.get(l.mediaId);
            if (m == null) {
                continue;
            }
            Map<String, String> c = caps.getOrDefault(l.mediaId, Map.of());
            String caption = c.containsKey(p.lang) ? c.get(p.lang) : c.get(Language.ORIGINAL.code());
            Optional<MediaView> v = mediaView(m, l.role, caption, maySign);
            if (v.isEmpty()) {
                continue;
            }
            views.add(v.get());
            if ("cover".equals(l.role)) {
                cover = v.get();
            } else if ("screenshot".equals(l.role)) {
                screenshot = v.get();
            }
        }
        DemoView demo = row.demoUrl() == null ? null : new DemoView(row.demoUrl(), screenshot);
        String publishedAt = row.publishedAt() == null ? null
                : row.publishedAt().toInstant(ZoneOffset.UTC).toString();
        return new EntryDetail(row.slug(), row.entryType(), formatOccurredAt(row), row.datePrecision(),
                row.status(), row.visibility(), p.lang, p.fallback, available, p.title(row.slug()), p.summary(),
                p.body(), tagViews(tagKeys.get(row.id()), labels, lang), cover, views, demo, publishedAt);
    }

    /** 按精度输出 YYYY、YYYY-MM 或 YYYY-MM-DD。 */
    static String formatOccurredAt(EntryRow row) {
        DatePrecision precision = DatePrecision.parse(row.datePrecision()).orElse(DatePrecision.DAY);
        return new OccurredAt(row.occurredAtInstant(), precision).format();
    }

    private Optional<MediaView> mediaView(MediaEntity m, String role, String caption, boolean maySign) {
        Optional<ResolvedUrl> url = urls.resolve(m, maySign);
        return url.map(u -> new MediaView(m.mediaId, m.mediaType, u.url(), u.expiresAt(), m.width, m.height,
                m.mimeType, m.originalFilename, caption, role));
    }

    private Map<String, MediaEntity> mediaById(Collection<String> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return mediaMapper.selectList(new QueryWrapper<MediaEntity>().in("media_id", new LinkedHashSet<>(ids)))
                .stream().collect(Collectors.toMap(m -> m.mediaId, m -> m));
    }

    private Map<Long, List<String>> tagKeysOf(List<Long> entryIds) {
        Map<Long, List<String>> out = new HashMap<>();
        for (EntryTagEntity t : entryTags.selectList(new QueryWrapper<EntryTagEntity>()
                .in("entry_id", entryIds).orderByAsc("tag_key"))) {
            out.computeIfAbsent(t.entryId, k -> new ArrayList<>()).add(t.tagKey);
        }
        return out;
    }

    private Map<String, Map<String, String>> labelsOf(Collection<List<String>> keyLists) {
        Set<String> keys = new LinkedHashSet<>();
        keyLists.forEach(keys::addAll);
        if (keys.isEmpty()) {
            return Map.of();
        }
        Map<String, Map<String, String>> out = new HashMap<>();
        for (TagLabelEntity l : tagLabels.selectList(new QueryWrapper<TagLabelEntity>().in("tag_key", keys))) {
            out.computeIfAbsent(l.tagKey, k -> new HashMap<>()).put(l.lang, l.label);
        }
        return out;
    }

    /** 当前语言的 label,缺失时回退原文语言,再回退 key。 */
    static String label(String key, Map<String, Map<String, String>> labels, Language lang) {
        Map<String, String> m = labels.getOrDefault(key, Map.of());
        String v = m.get(lang.code());
        if (v == null) {
            v = m.get(Language.ORIGINAL.code());
        }
        return v == null ? key : v;
    }

    private static List<TagView> tagViews(List<String> keys, Map<String, Map<String, String>> labels, Language lang) {
        if (keys == null) {
            return List.of();
        }
        return keys.stream().map(k -> new TagView(k, label(k, labels, lang))).toList();
    }

    private static Map<Long, Map<String, EntryTranslationEntity>> groupTranslations(
            List<EntryTranslationEntity> rows) {
        Map<Long, Map<String, EntryTranslationEntity>> out = new HashMap<>();
        for (EntryTranslationEntity t : rows) {
            out.computeIfAbsent(t.entryId, k -> new HashMap<>()).put(t.lang, t);
        }
        return out;
    }

    /** 选出要返回的语言版本。请求语言不存在时回退原文,并标记 fallback。 */
    private static Picked pick(Map<String, EntryTranslationEntity> byLang, Language requested) {
        if (byLang == null) {
            return new Picked(Language.ORIGINAL.code(), requested != Language.ORIGINAL, null);
        }
        EntryTranslationEntity t = byLang.get(requested.code());
        if (t != null) {
            return new Picked(requested.code(), false, t);
        }
        EntryTranslationEntity original = byLang.get(Language.ORIGINAL.code());
        return new Picked(Language.ORIGINAL.code(), true, original);
    }

    private record Picked(String lang, boolean fallback, EntryTranslationEntity t) {
        String title(String slugFallback) {
            return t == null || t.title == null ? slugFallback : t.title;
        }

        String summary() {
            return t == null ? null : t.summary;
        }

        String body() {
            return t == null ? null : t.bodyMd;
        }
    }
}
