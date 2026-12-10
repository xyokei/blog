package app.liferecord.core;

/** Tag 的稳定键,规则与 {@link Slug} 相同。 */
public record TagKey(String value) {

    public static final String FIELD = "tagKey";

    public static Result<TagKey> parse(String raw) {
        return parse(raw, KeyRules.DEFAULT_MAX_LENGTH);
    }

    public static Result<TagKey> parse(String raw, int maxLength) {
        return KeyRules.validate(FIELD, raw, maxLength).map(TagKey::new);
    }

    @Override
    public String toString() {
        return value;
    }
}
