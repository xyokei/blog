package app.liferecord.preview;

import app.liferecord.common.config.SiteProperties;
import app.liferecord.content.query.EntryQueryRepository;
import app.liferecord.content.query.EntryRow;
import app.liferecord.content.visibility.EntryAccessView;
import app.liferecord.content.visibility.VisibilityPolicy;
import app.liferecord.content.write.EntryTranslationEntity;
import app.liferecord.content.write.EntryTranslationMapper;
import app.liferecord.core.EntryStatus;
import app.liferecord.core.Language;
import app.liferecord.core.Result;
import app.liferecord.core.Slug;
import app.liferecord.media.EntryMediaEntity;
import app.liferecord.media.EntryMediaMapper;
import app.liferecord.media.MediaEntity;
import app.liferecord.media.MediaMapper;
import app.liferecord.media.MediaUrlResolver;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * 为分享预览生成带元数据的 index.html。只使用 visitorFilter():draft、members、不存在和非法 slug
 * 都得到同一份通用 index.html,不回显 slug。
 */
@Service
public class PreviewService {

    private static final Map<String, String> LOCALES = Map.of("zh", "zh_CN", "ja", "ja_JP", "en", "en_US");

    private final EntryQueryRepository repository;
    private final VisibilityPolicy policy;
    private final EntryTranslationMapper translations;
    private final EntryMediaMapper entryMedia;
    private final MediaMapper media;
    private final MediaUrlResolver urls;
    private final SiteProperties site;

    public PreviewService(EntryQueryRepository repository, VisibilityPolicy policy,
                          EntryTranslationMapper translations, EntryMediaMapper entryMedia, MediaMapper media,
                          MediaUrlResolver urls, SiteProperties site) {
        this.repository = repository;
        this.policy = policy;
        this.translations = translations;
        this.entryMedia = entryMedia;
        this.media = media;
        this.urls = urls;
        this.site = site;
    }

    /** 命中公开已发布的 Entry 时返回注入后的 HTML;其他情况返回空,由调用方输出通用页。 */
    public Optional<String> render(String indexHtml, String langCode, String slug) {
        Optional<Language> lang = Language.fromCode(langCode);
        if (lang.isEmpty() || Slug.parse(slug) instanceof Result.Err<Slug>) {
            return Optional.empty();
        }
        Optional<EntryRow> found = repository.findBySlug(policy.visitorFilter(), slug);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        EntryRow row = found.get();
        boolean visible = policy.canView(new app.liferecord.auth.Principal.Visitor(),
                new EntryAccessView(EntryStatus.parse(row.status()).orElse(EntryStatus.DRAFT), row.visibility()));
        if (!visible) {
            return Optional.empty();
        }

        Map<String, EntryTranslationEntity> byLang = new HashMap<>();
        for (EntryTranslationEntity t : translations.selectList(
                new QueryWrapper<EntryTranslationEntity>().eq("entry_id", row.id()))) {
            byLang.put(t.lang, t);
        }
        EntryTranslationEntity t = byLang.getOrDefault(lang.get().code(), byLang.get(Language.ORIGINAL.code()));
        if (t == null) {
            return Optional.empty();
        }

        PreviewInjector.Meta meta = new PreviewInjector.Meta(
                t.title,
                PreviewInjector.descriptionOf(t.summary, t.bodyMd),
                baseUrl() + "/" + lang.get().code() + "/posts/" + row.slug(),
                LOCALES.get(lang.get().code()),
                publicCoverUrl(row.id()).orElse(null));
        return Optional.of(PreviewInjector.inject(indexHtml, meta));
    }

    public String generic(String indexHtml) {
        return PreviewInjector.generic(indexHtml, site.title(), site.description());
    }

    /** 封面只有属于公开 bucket 时才有 og:image,私有媒体永远不出现在预览里。 */
    private Optional<String> publicCoverUrl(long entryId) {
        EntryMediaEntity link = entryMedia.selectOne(new QueryWrapper<EntryMediaEntity>()
                .eq("entry_id", entryId).eq("role", "cover").last("LIMIT 1"));
        if (link == null) {
            return Optional.empty();
        }
        MediaEntity m = media.selectById(link.mediaId);
        if (m == null || !"public".equals(m.bucket)) {
            return Optional.empty();
        }
        return urls.resolve(m, false).map(u -> u.url());
    }

    private String baseUrl() {
        String b = site.baseUrl().strip();
        return b.endsWith("/") ? b.substring(0, b.length() - 1) : b;
    }
}
