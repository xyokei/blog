package app.liferecord.core;

import java.util.regex.Pattern;

/** Slug 与 TagKey 共用的格式规则。 */
final class KeyRules {
    static final Pattern PATTERN = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+)*$");
    static final int DEFAULT_MAX_LENGTH = 100;

    private KeyRules() {
    }

    static Result<String> validate(String field, String raw, int maxLength) {
        if (raw == null || raw.isEmpty()) {
            return Result.err(field, "must not be empty");
        }
        if (raw.length() > maxLength) {
            return Result.err(field, "must be at most " + maxLength + " characters");
        }
        if (!PATTERN.matcher(raw).matches()) {
            return Result.err(field, "must match ^[a-z0-9]+(-[a-z0-9]+)*$");
        }
        return Result.ok(raw);
    }
}
