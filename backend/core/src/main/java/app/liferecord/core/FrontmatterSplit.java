package app.liferecord.core;

/**
 * 把 Markdown 文本切分为 Frontmatter 与正文。所有偏移都相对于原文本。
 *
 * @param yaml            两条 {@code ---} 之间的 YAML 文本
 * @param yamlFirstLine   YAML 第一行在文件中的行号(1 起)
 * @param yamlStart       YAML 起始偏移
 * @param closingStart    结束分隔行 {@code ---} 的起始偏移
 * @param bodyStart       正文起始偏移
 */
record FrontmatterSplit(String yaml, int yamlFirstLine, int yamlStart, int closingStart, int bodyStart,
                        String text) {

    String body() {
        return text.substring(bodyStart);
    }

    /** 失败时返回 Err,field 固定为 {@code frontmatter}。 */
    static Result<FrontmatterSplit> split(String text) {
        int pos = text.startsWith("\uFEFF") ? 1 : 0;
        int firstEnd = lineEnd(text, pos);
        if (!isDelimiter(text.substring(pos, firstEnd))) {
            return Result.err("frontmatter", "file must start with a '---' line");
        }
        int yamlStart = nextLine(text, firstEnd);
        int cursor = yamlStart;
        while (cursor < text.length()) {
            int end = lineEnd(text, cursor);
            if (isDelimiter(text.substring(cursor, end))) {
                String yaml = text.substring(yamlStart, cursor);
                int line = 2;
                return Result.ok(new FrontmatterSplit(yaml, line, yamlStart, cursor, nextLine(text, end), text));
            }
            cursor = nextLine(text, end);
        }
        return Result.err("frontmatter", "closing '---' line not found");
    }

    /** 行内容的结束偏移(不含 '\n',也不含前一个 '\r')。 */
    private static int lineEnd(String text, int from) {
        int nl = text.indexOf('\n', from);
        int end = nl < 0 ? text.length() : nl;
        if (end > from && text.charAt(end - 1) == '\r') {
            end--;
        }
        return end;
    }

    /** 从某行的内容结束偏移跳到下一行的起始偏移。 */
    private static int nextLine(String text, int lineEnd) {
        int nl = text.indexOf('\n', lineEnd);
        return nl < 0 ? text.length() : nl + 1;
    }

    private static boolean isDelimiter(String line) {
        return line.stripTrailing().equals("---");
    }
}
