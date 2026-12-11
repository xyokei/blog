package app.liferecord.preview;

/**
 * 向 index.html 的 {@code <!--LR_HEAD-->} 标记处注入 title、description 与 Open Graph 标签。
 * 只注入这几类标签,不注入正文。所有文本先清理控制字符并截断,再做 HTML 转义。
 */
public final class PreviewInjector {

    public static final String MARKER = "<!--LR_HEAD-->";
    static final int MAX_TITLE = 120;
    static final int MAX_DESCRIPTION = 200;
    static final int FALLBACK_DESCRIPTION_SOURCE = 160;

    /** 命中某个公开 Entry 时的元数据。{@code imageUrl} 只在封面属于公开 bucket 时有值。 */
    public record Meta(String title, String description, String url, String locale, String imageUrl) {
    }

    private PreviewInjector() {
    }

    public static String inject(String indexHtml, Meta meta) {
        String title = clean(meta.title(), MAX_TITLE);
        String description = clean(meta.description(), MAX_DESCRIPTION);
        StringBuilder sb = new StringBuilder();
        sb.append("<title>").append(escape(title)).append("</title>\n");
        sb.append(meta("name", "description", description));
        sb.append(meta("property", "og:title", title));
        sb.append(meta("property", "og:description", description));
        sb.append(meta("property", "og:type", "article"));
        sb.append(meta("property", "og:url", meta.url()));
        sb.append(meta("property", "og:locale", meta.locale()));
        if (meta.imageUrl() != null) {
            sb.append(meta("property", "og:image", meta.imageUrl()));
        }
        return indexHtml.replace(MARKER, sb.toString());
    }

    /** 站点默认标题与描述,用于不存在、草稿、members 和非法 slug 等所有"不公开"情形。 */
    public static String generic(String indexHtml, String siteTitle, String siteDescription) {
        String title = clean(siteTitle, MAX_TITLE);
        String description = clean(siteDescription, MAX_DESCRIPTION);
        StringBuilder sb = new StringBuilder();
        sb.append("<title>").append(escape(title)).append("</title>\n");
        sb.append(meta("name", "description", description));
        sb.append(meta("property", "og:title", title));
        sb.append(meta("property", "og:description", description));
        sb.append(meta("property", "og:type", "website"));
        return indexHtml.replace(MARKER, sb.toString());
    }

    /** summary 为空时取正文前 160 个字符(去掉 Markdown 标记字符,压缩空白)。 */
    public static String descriptionOf(String summary, String body) {
        if (summary != null && !summary.isBlank()) {
            return summary;
        }
        if (body == null) {
            return "";
        }
        String plain = body.replaceAll("[#*_`>\\[\\]()!~|-]", " ").replaceAll("\\s+", " ").strip();
        int end = plain.offsetByCodePoints(0, Math.min(FALLBACK_DESCRIPTION_SOURCE, plain.codePointCount(0, plain.length())));
        return plain.substring(0, end);
    }

    /** 控制字符与换行替换为空格,压缩连续空白,按码点截断。 */
    static String clean(String text, int maxCodePoints) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length());
        text.codePoints().forEach(cp -> sb.appendCodePoint(Character.isISOControl(cp)
                || cp == 0x2028 || cp == 0x2029 ? ' ' : cp));
        String collapsed = sb.toString().replaceAll("\\s+", " ").strip();
        if (collapsed.codePointCount(0, collapsed.length()) <= maxCodePoints) {
            return collapsed;
        }
        return collapsed.substring(0, collapsed.offsetByCodePoints(0, maxCodePoints));
    }

    /** 转义 & < > " ' */
    static String escape(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&' -> sb.append("&amp;");
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '"' -> sb.append("&quot;");
                case '\'' -> sb.append("&#39;");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    private static String meta(String attr, String key, String content) {
        return "<meta " + attr + "=\"" + key + "\" content=\"" + escape(content) + "\">\n";
    }
}
