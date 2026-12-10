package app.liferecord.core;

/** 解析 {@code <slug>.<lang>.md} 形式的文件名。 */
public record MarkdownFileName(String baseName, Language language) {

    public static final String FIELD = "fileName";

    public static Result<MarkdownFileName> parse(String path) {
        if (path == null) {
            return Result.err(FIELD, "must not be null");
        }
        String name = path.substring(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')) + 1);
        if (!name.endsWith(".md")) {
            return Result.err(FIELD, "must end with .md");
        }
        String stem = name.substring(0, name.length() - 3);
        int dot = stem.lastIndexOf('.');
        if (dot < 0) {
            return Result.err(FIELD, "must be <slug>.<lang>.md");
        }
        String base = stem.substring(0, dot);
        String code = stem.substring(dot + 1);
        Language lang = Language.fromCode(code).orElse(null);
        if (lang == null) {
            return Result.err(FIELD, "language suffix must be one of zh, ja, en");
        }
        if (Slug.parse(base) instanceof Result.Err<Slug>) {
            return Result.err(FIELD, "base name must be a valid slug");
        }
        return Result.ok(new MarkdownFileName(base, lang));
    }
}
