package app.liferecord.core;

/** Markdown 文件解析错误,指出文件名、行号(1 起)和字段名。 */
public record DocumentError(String file, int line, String field, String message) {
    @Override
    public String toString() {
        return file + ":" + line + ": " + field + ": " + message;
    }
}
