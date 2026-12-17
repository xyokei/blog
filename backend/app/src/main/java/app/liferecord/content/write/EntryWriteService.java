package app.liferecord.content.write;

import app.liferecord.common.NotFoundException;
import app.liferecord.common.SlugConflictException;
import app.liferecord.common.ValidationException;
import app.liferecord.common.cache.CacheInvalidator;
import app.liferecord.common.config.SiteProperties;
import app.liferecord.core.EntryCanonicalizer;
import app.liferecord.core.EntryPayload;
import app.liferecord.core.EntryStatus;
import app.liferecord.core.EntryValidator;
import app.liferecord.core.OccurredAt;
import app.liferecord.core.UploadedAt;
import app.liferecord.core.ValidationError;
import app.liferecord.core.Visibility;
import app.liferecord.media.MediaWriteRepository;
import app.liferecord.tag.TagWriteRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 创建、整体替换和删除 Entry。写入在单个事务中完成,任何校验失败或异常都整体回滚。
 * 缓存失效在事务提交之后进行,no-op 不失效缓存。
 */
@Service
public class EntryWriteService {

    private static final Logger LOG = LoggerFactory.getLogger(EntryWriteService.class);

    private final EntryValidator validator;
    private final SiteProperties site;
    private final EntryWriteRepository entries;
    private final TagWriteRepository tags;
    private final MediaWriteRepository media;
    private final CacheInvalidator cache;
    private final TransactionTemplate tx;
    private final Clock clock;

    public EntryWriteService(EntryValidator validator, SiteProperties site, EntryWriteRepository entries,
                             TagWriteRepository tags, MediaWriteRepository media, CacheInvalidator cache,
                             TransactionTemplate tx, Clock clock) {
        this.validator = validator;
        this.site = site;
        this.entries = entries;
        this.tags = tags;
        this.media = media;
        this.cache = cache;
        this.tx = tx;
        this.clock = clock;
    }

    public PutResult put(String pathSlug, EntryPayload payload) {
        List<ValidationError> errors = new ArrayList<>(validator.validate(payload));
        if (payload != null) {
            if (payload.slug() != null && !payload.slug().equals(pathSlug)) {
                errors.add(new ValidationError("slug", "must match the slug in the path"));
            }
            errors.addAll(policyErrors(payload));
        }
        if (!errors.isEmpty()) {
            throw new ValidationException(errors);
        }
        String hash = EntryCanonicalizer.contentHash(payload);
        PutResult result = tx.execute(status -> doPut(payload, hash));
        if (result.changed()) {
            cache.invalidateContent();
        }
        // 只记录 slug 与 content_hash,不记录正文
        LOG.info("entry put uid={} slug={} hash={} result={}", payload.id(), payload.slug(), hash, result.label());
        return result;
    }

    /** 按固定 id 删除(文章被设为隐藏时由 CLI 调用)。不存在返回 404。 */
    public void delete(String entryUid) {
        tx.executeWithoutResult(status -> {
            EntryEntity e = entries.lockByUid(entryUid)
                    .orElseThrow(() -> new NotFoundException("delete: entry does not exist"));
            entries.delete(e.id);
        });
        cache.invalidateContent();
        LOG.info("entry deleted uid={}", entryUid);
    }

    /** 校验器之外的站点策略:HTTPS 未声明时不能写 members;公开 Entry 不能引用私有 bucket 的媒体。 */
    private List<ValidationError> policyErrors(EntryPayload p) {
        List<ValidationError> errors = new ArrayList<>();
        if (Visibility.MEMBERS.equals(p.visibility()) && !site.https()) {
            errors.add(new ValidationError("visibility", "members content requires HTTPS to be declared"));
        }
        if (Visibility.PUBLIC.equals(p.visibility())) {
            for (int i = 0; i < p.media().size(); i++) {
                EntryPayload.MediaItem m = p.media().get(i);
                if (m != null && "private".equals(m.bucket())) {
                    errors.add(new ValidationError("media[" + i + "].bucket", "media " + m.id()
                            + " is in the private bucket but the entry is public"));
                }
            }
        }
        return errors;
    }

    private PutResult doPut(EntryPayload p, String hash) {
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC).truncatedTo(ChronoUnit.SECONDS);
        Optional<EntryEntity> existing = entries.lockByUid(p.id());
        // 目标 slug 不能被另一个条目占用(同一个条目改 slug 除外)
        Optional<EntryEntity> slugOwner = entries.lockBySlug(p.slug());
        if (slugOwner.isPresent() && (existing.isEmpty() || !slugOwner.get().id.equals(existing.get().id))) {
            throw new SlugConflictException();
        }
        if (existing.isPresent() && hash.equals(existing.get().contentHash)) {
            return new PutResult(false, false);
        }

        EntryStatus status = EntryStatus.parse(p.status()).orElseThrow();
        EntryEntity e = existing.orElseGet(EntryEntity::new);
        boolean created = existing.isEmpty();
        String previousStatus = created ? null : e.status;
        LocalDateTime previousPublishedAt = created ? null : e.publishedAt;

        e.uid = p.id();
        e.slug = p.slug();
        e.entryType = p.type();
        e.occurredAt = LocalDateTime.ofInstant(
                OccurredAt.parse(p.occurredAt(), p.precision()).orElseThrow().instant(), ZoneOffset.UTC);
        e.datePrecision = p.precision();
        e.status = status.value();
        e.visibility = p.visibility();
        e.originalLanguage = p.originalLanguage();
        e.demoUrl = p.demo() == null ? null : p.demo().url().strip();
        e.coverMediaId = p.cover();
        e.contentHash = hash;
        e.updatedAt = now;
        e.publishedAt = nextPublishedAt(status, previousStatus, previousPublishedAt, now);

        long entryId;
        if (created) {
            e.createdAt = now;
            entryId = entries.insert(e);
        } else {
            entryId = e.id;
            entries.update(e);
        }

        for (EntryPayload.MediaItem m : p.media()) {
            media.upsert(m, UploadedAt.parse(m.uploadedAt()).orElseThrow().instant()
                    .atOffset(ZoneOffset.UTC).toLocalDateTime());
        }
        entries.replaceTranslations(entryId, translationRows(p));
        tags.upsertTags(p.tags(), now);
        tags.replaceEntryTags(entryId, p.tags());
        media.replaceEntryMedia(entryId, p.media(), roles(p));
        return new PutResult(created, true);
    }

    /**
     * Published_At 状态机:draft 或不存在 -> published 写当前时间;保持 published 不变;
     * published -> draft 清空;draft 保持为空。
     */
    static LocalDateTime nextPublishedAt(EntryStatus status, String previousStatus,
                                         LocalDateTime previousPublishedAt, LocalDateTime now) {
        if (status != EntryStatus.PUBLISHED) {
            return null;
        }
        boolean wasPublished = EntryStatus.PUBLISHED.value().equals(previousStatus);
        return wasPublished && previousPublishedAt != null ? previousPublishedAt : now;
    }

    private static Map<String, EntryWriteRepository.TranslationRow> translationRows(EntryPayload p) {
        Map<String, EntryWriteRepository.TranslationRow> rows = new LinkedHashMap<>();
        p.translations().forEach((lang, t) -> rows.put(lang, new EntryWriteRepository.TranslationRow(
                t.title().strip(), t.summary() == null ? null : t.summary().strip(), t.body())));
        return rows;
    }

    /** cover 与 demo.screenshot 指向的媒体记为 cover/screenshot;其余沿用请求中的 role。 */
    private static List<String> roles(EntryPayload p) {
        String screenshot = p.demo() == null ? null : p.demo().screenshot();
        List<String> roles = new ArrayList<>();
        for (EntryPayload.MediaItem m : p.media()) {
            if (m.id().equals(p.cover())) {
                roles.add("cover");
            } else if (m.id().equals(screenshot)) {
                roles.add("screenshot");
            } else {
                roles.add(m.role());
            }
        }
        return roles;
    }
}
