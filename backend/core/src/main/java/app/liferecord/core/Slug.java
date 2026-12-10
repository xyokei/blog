package app.liferecord.core;

/** Entry 的全局唯一标识,小写字母、数字和连字符。 */
public record Slug(String value) {

    public static final String FIELD = "slug";

    public static Result<Slug> parse(String raw) {
        return parse(raw, KeyRules.DEFAULT_MAX_LENGTH);
    }

    public static Result<Slug> parse(String raw, int maxLength) {
        return KeyRules.validate(FIELD, raw, maxLength).map(Slug::new);
    }

    @Override
    public String toString() {
        return value;
    }
}
