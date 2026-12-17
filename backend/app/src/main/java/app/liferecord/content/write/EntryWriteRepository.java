package app.liferecord.content.write;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 唯一不带可见性过滤的 entries 访问入口,只给写服务使用(ArchUnit 约束依赖方)。
 * 必须在调用方的事务中使用。
 */
@Repository
public class EntryWriteRepository {

    private final EntryMapper entries;
    private final EntryTranslationMapper translations;

    public EntryWriteRepository(EntryMapper entries, EntryTranslationMapper translations) {
        this.entries = entries;
        this.translations = translations;
    }

    /** 按 slug 读取并加行锁,使同一 Slug 的并发写入串行化。 */
    public Optional<EntryEntity> lockBySlug(String slug) {
        return Optional.ofNullable(entries.selectOne(new QueryWrapper<EntryEntity>()
                .eq("slug", slug).last("FOR UPDATE")));
    }

    /** 按固定标识读取并加行锁。 */
    public Optional<EntryEntity> lockByUid(String uid) {
        return Optional.ofNullable(entries.selectOne(new QueryWrapper<EntryEntity>()
                .eq("uid", uid).last("FOR UPDATE")));
    }

    /** @return 新行的 id */
    public long insert(EntryEntity e) {
        entries.insert(e);
        return e.id;
    }

    /**
     * 整体更新除 uid 与 created_at 之外的列(slug 可以修改)。可空列为 null 时显式置 NULL
     * (默认的 updateById 会忽略 null,清空不了 published_at)。
     */
    public void update(EntryEntity e) {
        UpdateWrapper<EntryEntity> u = new UpdateWrapper<EntryEntity>()
                .eq("id", e.id)
                .set("slug", e.slug)
                .set("entry_type", e.entryType)
                .set("occurred_at", e.occurredAt)
                .set("date_precision", e.datePrecision)
                .set("status", e.status)
                .set("visibility", e.visibility)
                .set("original_language", e.originalLanguage)
                .set("content_hash", e.contentHash)
                .set("updated_at", e.updatedAt);
        setNullable(u, "demo_url", e.demoUrl);
        setNullable(u, "cover_media_id", e.coverMediaId);
        setNullable(u, "published_at", e.publishedAt);
        entries.update(null, u);
    }

    private static void setNullable(UpdateWrapper<EntryEntity> u, String column, Object value) {
        if (value == null) {
            u.setSql(column + " = NULL");
        } else {
            u.set(column, value);
        }
    }

    /** 整体替换该 Entry 的全部 Language_Version;请求中没有的语言被移除。 */
    public void replaceTranslations(long entryId, Map<String, TranslationRow> rows) {
        translations.delete(new QueryWrapper<EntryTranslationEntity>().eq("entry_id", entryId));
        for (Map.Entry<String, TranslationRow> r : rows.entrySet()) {
            EntryTranslationEntity t = new EntryTranslationEntity();
            t.entryId = entryId;
            t.lang = r.getKey();
            t.title = r.getValue().title();
            t.summary = r.getValue().summary();
            t.bodyMd = r.getValue().body();
            translations.insert(t);
        }
    }

    /** 删除 Entry。translations、tag 关联、media 关联和 caption 经外键级联删除;media 行保留。 */
    public void delete(long entryId) {
        entries.deleteById(entryId);
    }

    public record TranslationRow(String title, String summary, String body) {
    }
}
