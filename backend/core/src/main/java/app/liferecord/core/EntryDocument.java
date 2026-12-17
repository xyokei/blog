package app.liferecord.core;

import java.util.List;
import java.util.Objects;

/**
 * 一个 Markdown 文件解析后的文档对象。字段为文件中的原始取值(缺省为 null),不做默认值填充。
 * 非语言字段(type、occurredAt 等)以中文版本为准,其他语言版本中出现时由 {@link EntryAssembler} 比对并告警。
 */
public record EntryDocument(
        Language language,
        String id,
        String type,
        String occurredAt,
        String precision,
        String status,
        Boolean privateFlag,
        String title,
        String summary,
        List<TagRef> tags,
        String cover,
        DemoRef demo,
        List<MediaMeta> media,
        String body) {

    public EntryDocument {
        Objects.requireNonNull(language, "language");
        tags = tags == null ? List.of() : List.copyOf(tags);
        media = media == null ? List.of() : List.copyOf(media);
        body = body == null ? "" : body;
    }

    /** 正文中 {@code media:<ULID>} 引用的 ID(按出现顺序,去重)。 */
    public List<String> mediaRefs() {
        return BodyScanner.scan(body).stream()
                .filter(r -> r.kind() == BodyScanner.Kind.MEDIA)
                .map(BodyScanner.Ref::target)
                .distinct()
                .toList();
    }

    /** 正文中 {@code entry:<slug>} 引用的 Slug(按出现顺序,去重)。 */
    public List<String> entryLinks() {
        return BodyScanner.scan(body).stream()
                .filter(r -> r.kind() == BodyScanner.Kind.ENTRY)
                .map(BodyScanner.Ref::target)
                .distinct()
                .toList();
    }

    /** 正文中尚未上传的本地媒体路径引用(按出现顺序,去重)。 */
    public List<String> localMediaRefs() {
        return BodyScanner.scan(body).stream()
                .filter(r -> r.kind() == BodyScanner.Kind.LOCAL)
                .map(BodyScanner.Ref::target)
                .distinct()
                .toList();
    }
}
