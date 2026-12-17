package app.liferecord.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 把同一 Slug 的各语言 {@link EntryDocument} 合成一个 {@link EntryPayload}。
 * 非语言字段只取中文版本;其他语言版本中与之不一致的值产生警告并忽略。
 */
public final class EntryAssembler {

    /**
     * 组装结果。{@code hidden} 为 true 表示文章处于隐藏状态:不生成载荷,调用方应按 {@code id} 从服务器移除。
     * {@code payload} 在 {@code hidden} 或 {@code errors} 非空时为 null。
     */
    public record Assembly(EntryPayload payload, boolean hidden, String id, List<String> errors,
                           List<String> warnings) {
        public boolean isOk() {
            return errors.isEmpty();
        }
    }

    /** Frontmatter 中 status 的取值:published 发布;hidden 隐藏。draft 与缺省都按隐藏处理。 */
    public static final String STATUS_PUBLISHED = "published";

    private EntryAssembler() {
    }

    /**
     * @param knownSlugs 内部链接 {@code entry:<slug>} 允许指向的 Slug 集合
     */
    public static Assembly assemble(String slug, Map<Language, EntryDocument> docs, Set<String> knownSlugs,
                                    EntryValidator validator) {
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        EntryDocument zh = docs.get(Language.ORIGINAL);
        if (zh == null) {
            errors.add("missing the " + Language.ORIGINAL.code() + " (original language) version");
            return new Assembly(null, false, null, errors, warnings);
        }
        if (zh.id() == null) {
            errors.add("id: missing (it is generated automatically by 'lr publish')");
            return new Assembly(null, false, null, errors, warnings);
        }

        String status = zh.status();
        boolean published = STATUS_PUBLISHED.equals(status);
        boolean hidden = status == null || "hidden".equals(status) || "draft".equals(status);
        if (!published && !hidden) {
            errors.add("status: must be published or hidden");
            return new Assembly(null, false, zh.id(), errors, warnings);
        }
        if (hidden) {
            // 隐藏的文章不做内容校验,只需要 id 去服务器上移除
            return new Assembly(null, true, zh.id(), errors, warnings);
        }

        String visibility = Boolean.TRUE.equals(zh.privateFlag()) ? Visibility.MEMBERS : Visibility.PUBLIC;

        Map<String, EntryPayload.Translation> translations = new LinkedHashMap<>();
        for (Language lang : Language.values()) {
            EntryDocument d = docs.get(lang);
            if (d != null) {
                translations.put(lang.code(), new EntryPayload.Translation(d.title(), d.summary(), d.body()));
                if (lang != Language.ORIGINAL) {
                    warnNonLanguageDifferences(slug, zh, d, warnings);
                }
            }
        }

        List<EntryPayload.Tag> tags = assembleTags(slug, zh, docs, warnings);
        List<EntryPayload.MediaItem> media = assembleMedia(slug, zh, docs, warnings);
        EntryPayload.Demo demo = zh.demo() == null ? null : new EntryPayload.Demo(zh.demo().url(), zh.demo().screenshot());

        checkReferences(slug, zh, docs, media, visibility, knownSlugs, errors);

        EntryPayload payload = new EntryPayload(zh.id(), slug, zh.type(), zh.occurredAt(), zh.precision(),
                STATUS_PUBLISHED, visibility, Language.ORIGINAL.code(), translations, tags, media, demo, zh.cover());
        for (ValidationError e : validator.validate(payload)) {
            errors.add(e.field() + ": " + e.message());
        }
        return new Assembly(errors.isEmpty() ? payload : null, false, zh.id(), errors, warnings);
    }

    private static List<EntryPayload.Tag> assembleTags(String slug, EntryDocument zh,
                                                       Map<Language, EntryDocument> docs, List<String> warnings) {
        Map<String, Map<String, String>> labels = new LinkedHashMap<>();
        List<String> order = new ArrayList<>();
        for (TagRef t : zh.tags()) {
            if (!labels.containsKey(t.key())) {
                labels.put(t.key(), new LinkedHashMap<>());
                order.add(t.key());
            }
        }
        for (Language lang : Language.values()) {
            EntryDocument d = docs.get(lang);
            if (d == null) {
                continue;
            }
            for (TagRef t : d.tags()) {
                Map<String, String> m = labels.get(t.key());
                if (m == null) {
                    warnings.add(fileOf(slug, lang) + ": tag '" + t.key() + "' is not in the zh version, ignored");
                } else if (t.label() != null) {
                    m.put(lang.code(), t.label());
                }
            }
        }
        List<EntryPayload.Tag> out = new ArrayList<>();
        for (String key : order) {
            out.add(new EntryPayload.Tag(key, labels.get(key)));
        }
        return out;
    }

    private static List<EntryPayload.MediaItem> assembleMedia(String slug, EntryDocument zh,
                                                              Map<Language, EntryDocument> docs,
                                                              List<String> warnings) {
        Map<String, Map<String, String>> captions = new HashMap<>();
        Map<String, MediaMeta> zhMeta = new LinkedHashMap<>();
        for (MediaMeta m : zh.media()) {
            zhMeta.putIfAbsent(m.id(), m);
            captions.computeIfAbsent(m.id(), k -> new LinkedHashMap<>());
        }
        for (Language lang : Language.values()) {
            EntryDocument d = docs.get(lang);
            if (d == null) {
                continue;
            }
            for (MediaMeta m : d.media()) {
                MediaMeta base = zhMeta.get(m.id());
                if (base == null) {
                    warnings.add(fileOf(slug, lang) + ": media '" + m.id() + "' is not in the zh version, ignored");
                    continue;
                }
                if (m.caption() != null) {
                    captions.get(m.id()).put(lang.code(), m.caption());
                }
                if (lang != Language.ORIGINAL && differsFrom(base, m)) {
                    warnings.add(fileOf(slug, lang) + ": media '" + m.id()
                            + "' metadata differs from the zh version, ignored");
                }
            }
        }
        String coverId = zh.cover();
        String screenshotId = zh.demo() == null ? null : zh.demo().screenshot();
        List<EntryPayload.MediaItem> out = new ArrayList<>();
        for (MediaMeta m : zhMeta.values()) {
            String role = m.id().equals(coverId) ? "cover" : m.id().equals(screenshotId) ? "screenshot" : "item";
            out.add(new EntryPayload.MediaItem(m.id(), m.bucket(), m.ext(), m.mime(), m.type(), m.width(),
                    m.height(), m.bytes(), m.originalName(), m.uploadedAt(), captions.get(m.id()), role));
        }
        return out;
    }

    /** 比较非 caption 的元数据字段:翻译版本里写了且与中文版本不同才算不一致。 */
    private static boolean differsFrom(MediaMeta base, MediaMeta other) {
        return differs(base.bucket(), other.bucket()) || differs(base.ext(), other.ext())
                || differs(base.mime(), other.mime()) || differs(base.type(), other.type())
                || differs(base.width(), other.width()) || differs(base.height(), other.height())
                || differs(base.bytes(), other.bytes()) || differs(base.originalName(), other.originalName())
                || differs(base.uploadedAt(), other.uploadedAt());
    }

    private static void warnNonLanguageDifferences(String slug, EntryDocument zh, EntryDocument d,
                                                   List<String> warnings) {
        String file = fileOf(slug, d.language());
        check(file, "id", zh.id(), d.id(), warnings);
        check(file, "type", zh.type(), d.type(), warnings);
        check(file, "occurredAt", zh.occurredAt(), d.occurredAt(), warnings);
        check(file, "precision", zh.precision(), d.precision(), warnings);
        check(file, "status", zh.status(), d.status(), warnings);
        check(file, "private", zh.privateFlag(), d.privateFlag(), warnings);
        check(file, "cover", zh.cover(), d.cover(), warnings);
        check(file, "demo", zh.demo(), d.demo(), warnings);
    }

    private static void check(String file, String field, Object zhValue, Object other, List<String> warnings) {
        if (differs(zhValue, other)) {
            warnings.add(file + ": field '" + field + "' differs from the zh version, ignored");
        }
    }

    private static boolean differs(Object base, Object other) {
        return other != null && !Objects.equals(base, other);
    }

    private static void checkReferences(String slug, EntryDocument zh, Map<Language, EntryDocument> docs,
                                        List<EntryPayload.MediaItem> media, String visibility,
                                        Set<String> knownSlugs, List<String> errors) {
        Set<String> mediaIds = new java.util.HashSet<>();
        for (EntryPayload.MediaItem m : media) {
            mediaIds.add(m.id());
        }
        for (Language lang : Language.values()) {
            EntryDocument d = docs.get(lang);
            if (d == null) {
                continue;
            }
            String file = fileOf(slug, lang);
            if (!d.localMediaRefs().isEmpty()) {
                errors.add(file + ": has media that is not uploaded yet (" + String.join(", ", d.localMediaRefs())
                        + "); run 'lr media upload' first");
            }
            for (String id : d.mediaRefs()) {
                if (!mediaIds.contains(id)) {
                    errors.add(file + ": references media:" + id + " which is not listed in the zh media list");
                }
            }
            for (String target : d.entryLinks()) {
                if (!knownSlugs.contains(target)) {
                    errors.add(file + ": links to entry:" + target + " which does not exist");
                }
            }
        }
        if (Visibility.PUBLIC.equals(visibility)) {
            for (EntryPayload.MediaItem m : media) {
                if ("private".equals(m.bucket())) {
                    errors.add("media " + m.id() + " is in the private bucket but the entry is public");
                }
            }
        }
    }

    private static String fileOf(String slug, Language lang) {
        return slug + "." + lang.code() + ".md";
    }
}
