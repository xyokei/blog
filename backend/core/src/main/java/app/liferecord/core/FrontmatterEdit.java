package app.liferecord.core;

import java.util.Objects;

/** 对 Markdown 的 Frontmatter 做最小文本编辑。除新增的行之外,其余内容逐字节不变。 */
public final class FrontmatterEdit {

    private FrontmatterEdit() {
    }

    /**
     * 在 Frontmatter 的第一行插入 {@code id: <id>}。调用方应先确认文件里没有 id。
     * 沿用文件原有的换行风格。
     */
    public static Result<String> insertId(String content, String id) {
        Objects.requireNonNull(id, "id");
        Result<FrontmatterSplit> split = FrontmatterSplit.split(content);
        if (split instanceof Result.Err<FrontmatterSplit> e) {
            return new Result.Err<>(e.error());
        }
        FrontmatterSplit fm = split.orElseThrow();
        String eol = content.contains("\r\n") ? "\r\n" : "\n";
        StringBuilder out = new StringBuilder(content);
        out.insert(fm.yamlStart(), "id: " + id + eol);
        return Result.ok(out.toString());
    }
}
