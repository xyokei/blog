package app.liferecord.core;

import java.util.List;
import java.util.Map;

/**
 * {@code PUT /api/entries/{slug}} 的请求体(不可变模型)。{@code id} 是条目固定不变的标识(ULID),
 * 后端据此找到已有条目;{@code slug} 只决定网址,可以修改。字段保持原始字符串形式,
 * 由 {@link EntryValidator} 校验;缺省值在构造时填充(status=draft、visibility=public、
 * precision=day、originalLanguage=zh)。
 */
public record EntryPayload(
        String id,
        String slug,
        String type,
        String occurredAt,
        String precision,
        String status,
        String visibility,
        String originalLanguage,
        Map<String, Translation> translations,
        List<Tag> tags,
        List<MediaItem> media,
        Demo demo,
        String cover) {

    public EntryPayload {
        precision = precision == null ? DatePrecision.DEFAULT.value() : precision;
        status = status == null ? EntryStatus.DEFAULT.value() : status;
        visibility = visibility == null ? Visibility.PUBLIC : visibility;
        originalLanguage = originalLanguage == null ? Language.ORIGINAL.code() : originalLanguage;
        translations = Immutables.map(translations);
        tags = Immutables.list(tags);
        media = Immutables.list(media);
    }

    /** 某语言的文本内容。 */
    public record Translation(String title, String summary, String body) {
    }

    /** Tag:稳定键与各语言显示名(键为语言码)。 */
    public record Tag(String key, Map<String, String> labels) {
        public Tag {
            labels = Immutables.map(labels);
        }
    }

    /** 媒体引用及其元数据。{@code role} 缺省为 item;{@code captions} 的键为语言码。 */
    public record MediaItem(
            String id,
            String bucket,
            String ext,
            String mime,
            String type,
            Integer width,
            Integer height,
            Long bytes,
            String originalName,
            String uploadedAt,
            Map<String, String> captions,
            String role) {
        public MediaItem {
            role = role == null ? "item" : role;
            captions = Immutables.map(captions);
        }
    }

    /** Demo 类型的外链与可选截图(Media_ID)。 */
    public record Demo(String url, String screenshot) {
    }
}
