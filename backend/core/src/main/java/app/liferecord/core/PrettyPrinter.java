package app.liferecord.core;

/**
 * 把 {@link EntryDocument} 输出为规范化的 Markdown(字段顺序固定,字符串一律双引号)。
 * 只用于 round-trip 校验与可选的 {@code lr fmt};写回媒体引用使用 {@link MediaRefRewriter},不会整体重排文件。
 */
public final class PrettyPrinter {

    private PrettyPrinter() {
    }

    public static String print(EntryDocument d) {
        StringBuilder sb = new StringBuilder("---\n");
        scalar(sb, "id", d.id());
        scalar(sb, "type", d.type());
        scalar(sb, "occurredAt", d.occurredAt());
        scalar(sb, "precision", d.precision());
        scalar(sb, "status", d.status());
        if (d.privateFlag() != null) {
            sb.append("private: ").append(d.privateFlag()).append('\n');
        }
        scalar(sb, "title", d.title());
        scalar(sb, "summary", d.summary());
        if (!d.tags().isEmpty()) {
            sb.append("tags:\n");
            for (TagRef t : d.tags()) {
                sb.append("  - { key: ").append(quote(t.key()));
                if (t.label() != null) {
                    sb.append(", label: ").append(quote(t.label()));
                }
                sb.append(" }\n");
            }
        }
        scalar(sb, "cover", d.cover());
        if (d.demo() != null) {
            if (d.demo().url() == null && d.demo().screenshot() == null) {
                sb.append("demo: {}\n");
            } else {
                sb.append("demo:\n");
                nested(sb, "  ", "url", d.demo().url());
                nested(sb, "  ", "screenshot", d.demo().screenshot());
            }
        }
        if (!d.media().isEmpty()) {
            sb.append("media:\n");
            for (MediaMeta m : d.media()) {
                appendMedia(sb, m, "  ");
            }
        }
        sb.append("---\n");
        sb.append(d.body());
        return sb.toString();
    }

    /** 以块序列条目形式追加一个 media 条目;indent 为 "- " 之前的缩进。 */
    static void appendMedia(StringBuilder sb, MediaMeta m, String indent) {
        String cont = indent + "  ";
        sb.append(indent).append("- id: ").append(quote(m.id())).append('\n');
        nested(sb, cont, "bucket", m.bucket());
        nested(sb, cont, "ext", m.ext());
        nested(sb, cont, "mime", m.mime());
        nested(sb, cont, "type", m.type());
        if (m.width() != null) {
            sb.append(cont).append("width: ").append(m.width()).append('\n');
        }
        if (m.height() != null) {
            sb.append(cont).append("height: ").append(m.height()).append('\n');
        }
        if (m.bytes() != null) {
            sb.append(cont).append("bytes: ").append(m.bytes()).append('\n');
        }
        nested(sb, cont, "originalName", m.originalName());
        nested(sb, cont, "uploadedAt", m.uploadedAt());
        nested(sb, cont, "caption", m.caption());
    }

    private static void scalar(StringBuilder sb, String key, String value) {
        nested(sb, "", key, value);
    }

    private static void nested(StringBuilder sb, String indent, String key, String value) {
        if (value != null) {
            sb.append(indent).append(key).append(": ").append(quote(value)).append('\n');
        }
    }

    /** YAML 双引号标量。转义反斜杠、引号和控制字符,以及 YAML 视为换行的 U+0085、U+2028、U+2029。 */
    static String quote(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 2).append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '"' -> sb.append("\\\"");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20 || c == 0x7F || c == 0x85 || c == 0x2028 || c == 0x2029 || c == 0xFEFF) {
                        sb.append(String.format("\\u%04X", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.append('"').toString();
    }
}
