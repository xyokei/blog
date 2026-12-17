package app.liferecord.core;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 校验 {@link EntryPayload}。错误的 field 使用 JSON 路径,如 {@code media[0].ext}、{@code translations.zh.title}。
 */
public final class EntryValidator {

    private static final Set<String> BUCKETS = Set.of("public", "private");
    private static final Set<String> MEDIA_TYPES = Set.of("image", "video");
    private static final Set<String> ROLES = Set.of("item", "cover", "screenshot");

    private final AllowedExtensions allowedExtensions;
    private final int maxSlugLength;

    public EntryValidator() {
        this(AllowedExtensions.DEFAULT, 100);
    }

    public EntryValidator(AllowedExtensions allowedExtensions, int maxSlugLength) {
        this.allowedExtensions = allowedExtensions;
        this.maxSlugLength = maxSlugLength;
    }

    /** 返回全部错误;空列表表示合法。 */
    public List<ValidationError> validate(EntryPayload p) {
        List<ValidationError> errors = new ArrayList<>();
        if (p == null) {
            errors.add(new ValidationError("payload", "must not be null"));
            return errors;
        }
        if (p.id() == null) {
            errors.add(new ValidationError("id", "is required"));
        } else if (Ulid.parse(p.id()) instanceof Result.Err<Ulid>) {
            errors.add(new ValidationError("id", "must be a 26-character ULID"));
        }
        addIfErr(errors, Slug.parse(p.slug(), maxSlugLength), "slug");
        EntryType type = null;
        if (p.type() == null) {
            errors.add(new ValidationError("type", "is required"));
        } else {
            type = EntryType.fromValue(p.type()).orElse(null);
            if (type == null) {
                errors.add(new ValidationError("type", "must be one of article, note, gallery, milestone, demo"));
            }
        }
        validateOccurredAt(p, errors);
        addIfErr(errors, EntryStatus.parse(p.status()), "status");
        if (!Visibility.isWritable(p.visibility())) {
            errors.add(new ValidationError("visibility", "must be one of public, members"));
        }
        if (!Language.ORIGINAL.code().equals(p.originalLanguage())) {
            errors.add(new ValidationError("originalLanguage", "must be " + Language.ORIGINAL.code()));
        }
        validateTranslations(p, type, errors);
        validateTags(p, errors);
        Set<String> mediaIds = validateMedia(p, errors);
        validateCoverAndDemo(p, type, mediaIds, errors);
        return errors;
    }

    private void validateOccurredAt(EntryPayload p, List<ValidationError> errors) {
        Result<DatePrecision> precision = DatePrecision.parse(p.precision());
        if (precision instanceof Result.Err<DatePrecision> e) {
            errors.add(new ValidationError("precision", e.error().message()));
            return;
        }
        if (p.occurredAt() == null) {
            errors.add(new ValidationError("occurredAt", "is required"));
            return;
        }
        addIfErr(errors, OccurredAt.parse(p.occurredAt(), precision.orElseThrow()), "occurredAt");
    }

    private void validateTranslations(EntryPayload p, EntryType type, List<ValidationError> errors) {
        for (Map.Entry<String, EntryPayload.Translation> e : p.translations().entrySet()) {
            String lang = e.getKey();
            String path = "translations." + lang;
            if (Language.fromCode(lang).isEmpty()) {
                errors.add(new ValidationError(path, "language must be one of zh, ja, en"));
                continue;
            }
            EntryPayload.Translation t = e.getValue();
            if (t == null) {
                errors.add(new ValidationError(path, "must not be null"));
                continue;
            }
            if (isBlank(t.title())) {
                errors.add(new ValidationError(path + ".title", "is required"));
            } else if (t.title().length() > 255) {
                errors.add(new ValidationError(path + ".title", "must be at most 255 characters"));
            }
            if (t.summary() != null && t.summary().length() > 1000) {
                errors.add(new ValidationError(path + ".summary", "must be at most 1000 characters"));
            }
            if (t.body() == null) {
                errors.add(new ValidationError(path + ".body", "is required"));
            }
        }
        EntryPayload.Translation zh = p.translations().get(Language.ORIGINAL.code());
        if (zh == null) {
            errors.add(new ValidationError("translations.zh", "the original language version is required"));
        } else if (type == EntryType.DEMO && isBlank(zh.summary())) {
            errors.add(new ValidationError("translations.zh.summary", "is required for demo entries"));
        }
    }

    private void validateTags(EntryPayload p, List<ValidationError> errors) {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < p.tags().size(); i++) {
            EntryPayload.Tag tag = p.tags().get(i);
            String path = "tags[" + i + "]";
            if (tag == null) {
                errors.add(new ValidationError(path, "must not be null"));
                continue;
            }
            Result<TagKey> key = TagKey.parse(tag.key(), maxSlugLength);
            if (key instanceof Result.Err<TagKey> e) {
                errors.add(new ValidationError(path + ".key", e.error().message()));
            } else if (!seen.add(tag.key())) {
                errors.add(new ValidationError(path + ".key", "is duplicated"));
            }
            for (Map.Entry<String, String> l : tag.labels().entrySet()) {
                String lp = path + ".labels." + l.getKey();
                if (Language.fromCode(l.getKey()).isEmpty()) {
                    errors.add(new ValidationError(lp, "language must be one of zh, ja, en"));
                } else if (isBlank(l.getValue()) || l.getValue().length() > 100) {
                    errors.add(new ValidationError(lp, "must be 1-100 characters"));
                }
            }
        }
    }

    /** 校验媒体,返回合法且不重复的 Media_ID 集合。 */
    private Set<String> validateMedia(EntryPayload p, List<ValidationError> errors) {
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < p.media().size(); i++) {
            EntryPayload.MediaItem m = p.media().get(i);
            String path = "media[" + i + "]";
            if (m == null) {
                errors.add(new ValidationError(path, "must not be null"));
                continue;
            }
            Result<Ulid> id = Ulid.parse(m.id());
            if (id instanceof Result.Err<Ulid> e) {
                errors.add(new ValidationError(path + ".id", e.error().message()));
            } else if (!ids.add(m.id())) {
                errors.add(new ValidationError(path + ".id", "is duplicated"));
            }
            if (m.bucket() == null || !BUCKETS.contains(m.bucket())) {
                errors.add(new ValidationError(path + ".bucket", "must be one of public, private"));
            }
            if (m.ext() == null || !m.ext().equals(m.ext().toLowerCase(java.util.Locale.ROOT))
                    || !allowedExtensions.isAllowed(m.ext())) {
                errors.add(new ValidationError(path + ".ext", "must be a lowercase allowed extension"));
            }
            if (isBlank(m.mime()) || m.mime().length() > 64) {
                errors.add(new ValidationError(path + ".mime", "must be 1-64 characters"));
            }
            if (m.type() == null || !MEDIA_TYPES.contains(m.type())) {
                errors.add(new ValidationError(path + ".type", "must be one of image, video"));
            }
            if (m.width() != null && m.width() <= 0) {
                errors.add(new ValidationError(path + ".width", "must be positive"));
            }
            if (m.height() != null && m.height() <= 0) {
                errors.add(new ValidationError(path + ".height", "must be positive"));
            }
            if (m.bytes() == null || m.bytes() < 0) {
                errors.add(new ValidationError(path + ".bytes", "is required and must not be negative"));
            }
            if (isBlank(m.originalName()) || m.originalName().length() > 255) {
                errors.add(new ValidationError(path + ".originalName", "must be 1-255 characters"));
            }
            validateUploadedAt(m, id, path, errors);
            if (m.role() == null || !ROLES.contains(m.role())) {
                errors.add(new ValidationError(path + ".role", "must be one of item, cover, screenshot"));
            }
            for (Map.Entry<String, String> c : m.captions().entrySet()) {
                String cp = path + ".captions." + c.getKey();
                if (Language.fromCode(c.getKey()).isEmpty()) {
                    errors.add(new ValidationError(cp, "language must be one of zh, ja, en"));
                } else if (c.getValue() == null || c.getValue().length() > 500) {
                    errors.add(new ValidationError(cp, "must be at most 500 characters"));
                }
            }
        }
        return ids;
    }

    private void validateUploadedAt(EntryPayload.MediaItem m, Result<Ulid> id, String path,
                                    List<ValidationError> errors) {
        if (m.uploadedAt() == null) {
            errors.add(new ValidationError(path + ".uploadedAt", "is required"));
            return;
        }
        Result<UploadedAt> at = UploadedAt.parse(m.uploadedAt());
        if (at instanceof Result.Err<UploadedAt> e) {
            errors.add(new ValidationError(path + ".uploadedAt", e.error().message()));
            return;
        }
        if (id instanceof Result.Ok<Ulid> ok) {
            Result<MediaIdentity> check = MediaIdentity.check(ok.value(), at.orElseThrow());
            if (check instanceof Result.Err<MediaIdentity> e) {
                errors.add(new ValidationError(path + ".uploadedAt", e.error().message()));
            }
        }
    }

    private void validateCoverAndDemo(EntryPayload p, EntryType type, Set<String> mediaIds,
                                      List<ValidationError> errors) {
        if (p.cover() != null && !mediaIds.contains(p.cover())) {
            errors.add(new ValidationError("cover", "must refer to an id listed in media"));
        }
        EntryPayload.Demo demo = p.demo();
        if (type == EntryType.DEMO) {
            if (demo == null || isBlank(demo.url())) {
                errors.add(new ValidationError("demo.url", "is required for demo entries"));
            } else if (!isAbsoluteHttpUrl(demo.url())) {
                errors.add(new ValidationError("demo.url", "must be an absolute http or https URL"));
            }
        } else if (demo != null) {
            errors.add(new ValidationError("demo", "is only allowed for demo entries"));
        }
        if (demo != null && demo.screenshot() != null && !mediaIds.contains(demo.screenshot())) {
            errors.add(new ValidationError("demo.screenshot", "must refer to an id listed in media"));
        }
    }

    static boolean isAbsoluteHttpUrl(String url) {
        if (url.length() > 2048) {
            return false;
        }
        try {
            URI uri = new URI(url);
            String scheme = uri.getScheme();
            return scheme != null
                    && (scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))
                    && uri.getHost() != null;
        } catch (URISyntaxException e) {
            return false;
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static <T> void addIfErr(List<ValidationError> errors, Result<T> r, String field) {
        if (r instanceof Result.Err<T> e) {
            errors.add(new ValidationError(field, e.error().message()));
        }
    }
}
