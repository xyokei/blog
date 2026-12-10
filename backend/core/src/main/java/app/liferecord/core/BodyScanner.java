package app.liferecord.core;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 扫描 Markdown 正文中的链接/图片目标。跳过围栏代码块和行内代码。
 * 识别三类目标:{@code media:<id>}、{@code entry:<slug>}、本地媒体文件路径(尚未上传)。
 */
public final class BodyScanner {

    public enum Kind { MEDIA, ENTRY, LOCAL }

    /**
     * @param target      MEDIA 为 id,ENTRY 为 slug,LOCAL 为路径(不含前缀)
     * @param targetStart 目标文本在正文中的起始偏移(含前缀)
     * @param targetEnd   目标文本结束偏移(不含)
     * @param line        正文内的行号(1 起)
     */
    public record Ref(Kind kind, String target, int targetStart, int targetEnd, int line) {
    }

    private static final Pattern LINK =
            Pattern.compile("(!?)\\[([^\\]\\n]*)\\]\\(<?([^)\\s>]+)>?(?:\\s+\"[^\"\\n]*\")?\\)");
    private static final Pattern INLINE_CODE = Pattern.compile("(`+)(.+?)\\1");
    private static final Pattern SCHEME = Pattern.compile("^[A-Za-z][A-Za-z0-9+.-]*:.*");
    private static final String MEDIA_PREFIX = "media:";
    private static final String ENTRY_PREFIX = "entry:";

    private BodyScanner() {
    }

    public static List<Ref> scan(String body) {
        String masked = maskCode(body);
        List<Ref> refs = new ArrayList<>();
        Matcher m = LINK.matcher(masked);
        while (m.find()) {
            String target = m.group(3);
            int start = m.start(3);
            int end = m.end(3);
            Ref ref = classify(target, start, end, lineOf(masked, start));
            if (ref != null) {
                refs.add(ref);
            }
        }
        return refs;
    }

    private static Ref classify(String target, int start, int end, int line) {
        if (target.startsWith(MEDIA_PREFIX)) {
            return new Ref(Kind.MEDIA, target.substring(MEDIA_PREFIX.length()), start, end, line);
        }
        if (target.startsWith(ENTRY_PREFIX)) {
            return new Ref(Kind.ENTRY, target.substring(ENTRY_PREFIX.length()), start, end, line);
        }
        if (SCHEME.matcher(target).matches() || target.startsWith("#") || target.startsWith("/")
                || target.startsWith("//")) {
            return null;
        }
        String path = target;
        int cut = indexOfAny(path, '?', '#');
        if (cut >= 0) {
            path = path.substring(0, cut);
        }
        int dot = path.lastIndexOf('.');
        if (dot < 0 || !AllowedExtensions.DEFAULT.isAllowed(path.substring(dot + 1))) {
            return null;
        }
        return new Ref(Kind.LOCAL, target, start, end, line);
    }

    private static int indexOfAny(String s, char a, char b) {
        int i = s.indexOf(a);
        int j = s.indexOf(b);
        if (i < 0) {
            return j;
        }
        return j < 0 ? i : Math.min(i, j);
    }

    private static int lineOf(String text, int offset) {
        int line = 1;
        for (int i = 0; i < offset; i++) {
            if (text.charAt(i) == '\n') {
                line++;
            }
        }
        return line;
    }

    /** 把代码块和行内代码替换为同长度的空格,保持偏移不变。 */
    private static String maskCode(String body) {
        StringBuilder out = new StringBuilder(body.length());
        int pos = 0;
        char fence = 0;
        int fenceLen = 0;
        while (pos < body.length()) {
            int nl = body.indexOf('\n', pos);
            int lineEnd = nl < 0 ? body.length() : nl;
            int next = nl < 0 ? body.length() : nl + 1;
            String line = body.substring(pos, lineEnd);
            String stripped = line.stripLeading();
            boolean indentOk = line.length() - stripped.length() <= 3;
            if (fence != 0) {
                out.append(blank(line));
                if (indentOk && isFenceClose(stripped, fence, fenceLen)) {
                    fence = 0;
                }
            } else if (indentOk && (stripped.startsWith("```") || stripped.startsWith("~~~"))) {
                fence = stripped.charAt(0);
                fenceLen = leadingRun(stripped, fence);
                out.append(blank(line));
            } else {
                out.append(maskInline(line));
            }
            if (nl >= 0) {
                out.append('\n');
            }
            pos = next;
        }
        return out.toString();
    }

    private static boolean isFenceClose(String stripped, char fence, int fenceLen) {
        int run = leadingRun(stripped, fence);
        return run >= fenceLen && stripped.substring(run).isBlank();
    }

    private static int leadingRun(String s, char c) {
        int i = 0;
        while (i < s.length() && s.charAt(i) == c) {
            i++;
        }
        return i;
    }

    private static String maskInline(String line) {
        if (line.indexOf('`') < 0) {
            return line;
        }
        StringBuilder sb = new StringBuilder(line);
        Matcher m = INLINE_CODE.matcher(line);
        while (m.find()) {
            for (int i = m.start(); i < m.end(); i++) {
                sb.setCharAt(i, ' ');
            }
        }
        return sb.toString();
    }

    /** 保留 '\r',其余替换为空格。 */
    private static String blank(String line) {
        StringBuilder sb = new StringBuilder(line.length());
        for (int i = 0; i < line.length(); i++) {
            sb.append(line.charAt(i) == '\r' ? '\r' : ' ');
        }
        return sb.toString();
    }
}
