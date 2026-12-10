package app.liferecord.core;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;
import org.yaml.snakeyaml.nodes.Tag;

/**
 * 媒体上传后的最小文本编辑:
 * <ol>
 *   <li>把正文中的本地路径引用替换为 {@code media:<ULID>}。</li>
 *   <li>在 Frontmatter 的 {@code media:} 区块末尾追加条目(区块不存在时在 Frontmatter 末尾新建)。</li>
 * </ol>
 * 除被替换的引用目标与新追加的行之外,其余字节保持不变,包括换行风格、注释和字段顺序。
 */
public final class MediaRefRewriter {

    /** 一个尚未上传的本地引用。{@code line} 为文件中的行号(1 起)。 */
    public record LocalRef(String path, int line) {
    }

    private static final Pattern EMPTY_FLOW = Pattern.compile("^media:\\s*\\[\\s*\\]\\s*(#.*)?$");

    private MediaRefRewriter() {
    }

    /** 列出正文中尚未上传的本地媒体引用(含重复出现)。 */
    public static Result<List<LocalRef>> localRefs(String content) {
        Result<FrontmatterSplit> split = FrontmatterSplit.split(content);
        if (split instanceof Result.Err<FrontmatterSplit> e) {
            return new Result.Err<>(e.error());
        }
        FrontmatterSplit fm = split.orElseThrow();
        int bodyFirstLine = lineNumberAt(content, fm.bodyStart());
        List<LocalRef> out = new ArrayList<>();
        for (BodyScanner.Ref r : BodyScanner.scan(fm.body())) {
            if (r.kind() == BodyScanner.Kind.LOCAL) {
                out.add(new LocalRef(r.target(), bodyFirstLine + r.line() - 1));
            }
        }
        return Result.ok(out);
    }

    /**
     * @param uploadedByPath 本地路径(与 Markdown 中的写法一致)到上传结果的映射;不在映射中的引用不处理
     * @return 改写后的全文;没有需要处理的引用时原样返回
     */
    public static Result<String> rewrite(String content, Map<String, MediaMeta> uploadedByPath) {
        Result<FrontmatterSplit> split = FrontmatterSplit.split(content);
        if (split instanceof Result.Err<FrontmatterSplit> e) {
            return new Result.Err<>(e.error());
        }
        FrontmatterSplit fm = split.orElseThrow();

        List<BodyScanner.Ref> targets = new ArrayList<>();
        Map<String, MediaMeta> toAppend = new LinkedHashMap<>();
        for (BodyScanner.Ref r : BodyScanner.scan(fm.body())) {
            MediaMeta meta = r.kind() == BodyScanner.Kind.LOCAL ? uploadedByPath.get(r.target()) : null;
            if (meta != null) {
                targets.add(r);
                toAppend.putIfAbsent(meta.id(), meta);
            }
        }
        if (targets.isEmpty()) {
            return Result.ok(content);
        }

        // 先改正文(偏移靠后),再改 Frontmatter(偏移靠前),两者互不影响。
        StringBuilder out = new StringBuilder(content);
        for (int i = targets.size() - 1; i >= 0; i--) {
            BodyScanner.Ref r = targets.get(i);
            out.replace(fm.bodyStart() + r.targetStart(), fm.bodyStart() + r.targetEnd(),
                    "media:" + uploadedByPath.get(r.target()).id());
        }

        String eol = content.contains("\r\n") ? "\r\n" : "\n";
        Result<Edit> edit = frontmatterEdit(fm, toAppend, eol);
        if (edit instanceof Result.Err<Edit> e) {
            return new Result.Err<>(e.error());
        }
        Edit ed = edit.orElseThrow();
        out.replace(ed.start(), ed.end(), ed.text());
        return Result.ok(out.toString());
    }

    /** 对原文本 [start, end) 的替换。 */
    private record Edit(int start, int end, String text) {
    }

    private static Result<Edit> frontmatterEdit(FrontmatterSplit fm, Map<String, MediaMeta> toAppend, String eol) {
        Node root;
        try {
            LoaderOptions options = new LoaderOptions();
            options.setAllowDuplicateKeys(false);
            options.setMaxAliasesForCollections(10);
            root = new Yaml(options).compose(new StringReader(fm.yaml()));
        } catch (YAMLException e) {
            return Result.err("frontmatter", "invalid YAML: " + firstLine(e.getMessage()));
        }
        if (root != null && !(root instanceof MappingNode)) {
            return Result.err("frontmatter", "must be a YAML mapping");
        }
        NodeTuple mediaTuple = null;
        if (root != null) {
            for (NodeTuple t : ((MappingNode) root).getValue()) {
                if (t.getKeyNode() instanceof ScalarNode k && "media".equals(k.getValue())) {
                    mediaTuple = t;
                }
            }
        }

        // 没有 media: 区块 -> 在结束分隔行之前新建
        if (mediaTuple == null) {
            StringBuilder sb = new StringBuilder("media:\n");
            appendEntries(sb, toAppend.values(), "  ");
            return Result.ok(new Edit(fm.closingStart(), fm.closingStart(), withEol(sb, eol)));
        }

        String yaml = fm.yaml();
        int[] lineStarts = lineStarts(yaml);
        Node value = mediaTuple.getValueNode();

        // media: (空值) -> 紧跟在键所在行之后追加
        if (value instanceof ScalarNode s && s.getTag() == Tag.NULL) {
            int keyLine = mediaTuple.getKeyNode().getStartMark().getLine();
            StringBuilder sb = new StringBuilder();
            appendEntries(sb, toAppend.values(), "  ");
            int at = fm.yamlStart() + lineStart(lineStarts, keyLine + 1, yaml.length());
            return Result.ok(new Edit(at, at, withEol(sb, eol)));
        }
        if (!(value instanceof SequenceNode seq)) {
            return Result.err("media", "must be a list");
        }

        Set<String> existing = existingIds(seq);
        List<MediaMeta> fresh = new ArrayList<>();
        for (MediaMeta m : toAppend.values()) {
            if (!existing.contains(m.id())) {
                fresh.add(m);
            }
        }

        if (seq.getFlowStyle() == org.yaml.snakeyaml.DumperOptions.FlowStyle.FLOW) {
            int keyLine = mediaTuple.getKeyNode().getStartMark().getLine();
            int s = fm.yamlStart() + lineStart(lineStarts, keyLine, yaml.length());
            int e = fm.yamlStart() + lineStart(lineStarts, keyLine + 1, yaml.length());
            String lineText = stripEol(fm.text().substring(s, e));
            if (!seq.getValue().isEmpty() || !EMPTY_FLOW.matcher(lineText).matches()) {
                return Result.err("media", "flow-style media list is not supported; use a block list");
            }
            StringBuilder sb = new StringBuilder("media:\n");
            appendEntries(sb, fresh, "  ");
            return Result.ok(new Edit(s, e, withEol(sb, eol)));
        }
        if (fresh.isEmpty()) {
            return Result.ok(new Edit(0, 0, ""));
        }

        // 块序列 -> 在最后一个条目所在行之后追加,沿用现有条目的缩进
        int firstItemLine = seq.getValue().get(0).getStartMark().getLine();
        String indent = leadingWhitespace(lineText(yaml, lineStarts, firstItemLine));
        int lastLine = seq.getEndMark().getLine();
        if (seq.getEndMark().getColumn() == 0) {
            lastLine--;
        }
        while (lastLine > firstItemLine && isBlankOrComment(lineText(yaml, lineStarts, lastLine))) {
            lastLine--;
        }
        StringBuilder sb = new StringBuilder();
        appendEntries(sb, fresh, indent);
        int at = fm.yamlStart() + lineStart(lineStarts, lastLine + 1, yaml.length());
        return Result.ok(new Edit(at, at, withEol(sb, eol)));
    }

    private static Set<String> existingIds(SequenceNode seq) {
        Set<String> ids = new HashSet<>();
        for (Node item : seq.getValue()) {
            if (item instanceof MappingNode m) {
                for (NodeTuple t : m.getValue()) {
                    if (t.getKeyNode() instanceof ScalarNode k && "id".equals(k.getValue())
                            && t.getValueNode() instanceof ScalarNode v) {
                        ids.add(v.getValue());
                    }
                }
            }
        }
        return ids;
    }

    private static void appendEntries(StringBuilder sb, Iterable<MediaMeta> entries, String indent) {
        for (MediaMeta m : entries) {
            PrettyPrinter.appendMedia(sb, m, indent);
        }
    }

    private static String withEol(StringBuilder sb, String eol) {
        return "\n".equals(eol) ? sb.toString() : sb.toString().replace("\n", eol);
    }

    private static int[] lineStarts(String text) {
        List<Integer> starts = new ArrayList<>();
        starts.add(0);
        int i = text.indexOf('\n');
        while (i >= 0) {
            starts.add(i + 1);
            i = text.indexOf('\n', i + 1);
        }
        return starts.stream().mapToInt(Integer::intValue).toArray();
    }

    /** 第 line 行(0 起)的起始偏移;超出范围时返回文本末尾。 */
    private static int lineStart(int[] starts, int line, int textLength) {
        return line < starts.length ? starts[line] : textLength;
    }

    private static String lineText(String yaml, int[] starts, int line) {
        int s = lineStart(starts, line, yaml.length());
        int e = lineStart(starts, line + 1, yaml.length());
        return stripEol(yaml.substring(s, e));
    }

    private static String stripEol(String s) {
        int end = s.length();
        if (end > 0 && s.charAt(end - 1) == '\n') {
            end--;
        }
        if (end > 0 && s.charAt(end - 1) == '\r') {
            end--;
        }
        return s.substring(0, end);
    }

    private static String leadingWhitespace(String line) {
        int i = 0;
        while (i < line.length() && (line.charAt(i) == ' ' || line.charAt(i) == '\t')) {
            i++;
        }
        return line.substring(0, i);
    }

    private static boolean isBlankOrComment(String line) {
        String t = line.strip();
        return t.isEmpty() || t.startsWith("#");
    }

    private static int lineNumberAt(String text, int offset) {
        int line = 1;
        for (int i = 0; i < offset && i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                line++;
            }
        }
        return line;
    }

    private static String firstLine(String s) {
        if (s == null) {
            return "";
        }
        int nl = s.indexOf('\n');
        return nl < 0 ? s : s.substring(0, nl);
    }
}
