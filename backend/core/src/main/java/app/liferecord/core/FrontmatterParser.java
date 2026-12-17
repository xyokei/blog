package app.liferecord.core;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.error.MarkedYAMLException;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;
import org.yaml.snakeyaml.nodes.Tag;

/**
 * 解析带 YAML Frontmatter 的 Markdown 文件。标量一律按文本读取(不做 YAML 隐式类型转换),
 * 所以 {@code occurredAt: 2009-07} 不会被当作日期。错误携带文件名、行号和字段名。
 */
public final class FrontmatterParser {

    private static final Set<String> KNOWN = Set.of("id", "type", "occurredAt", "precision", "status", "private",
            "title", "summary", "tags", "cover", "demo", "media");

    private FrontmatterParser() {
    }

    /** 由文件名中的语言后缀确定语言。 */
    public static ParseResult parse(String fileName, String text) {
        Result<MarkdownFileName> name = MarkdownFileName.parse(fileName);
        if (name instanceof Result.Err<MarkdownFileName> e) {
            return new ParseResult(null, List.of(new DocumentError(fileName, 1, e.error().field(),
                    e.error().message())), List.of());
        }
        return parse(fileName, text, name.orElseThrow().language());
    }

    public static ParseResult parse(String fileName, String text, Language language) {
        Ctx ctx = new Ctx(fileName);
        Result<FrontmatterSplit> split = FrontmatterSplit.split(text);
        if (split instanceof Result.Err<FrontmatterSplit> e) {
            ctx.error(1, e.error().field(), e.error().message());
            return ctx.result(null);
        }
        FrontmatterSplit fm = split.orElseThrow();
        ctx.lineOffset = fm.yamlFirstLine();

        Node root;
        try {
            LoaderOptions options = new LoaderOptions();
            options.setAllowDuplicateKeys(false);
            options.setMaxAliasesForCollections(10);
            options.setAllowRecursiveKeys(false);
            options.setCodePointLimit(Math.max(3 * 1024 * 1024, fm.yaml().length() + 1));
            root = new Yaml(options).compose(new StringReader(fm.yaml()));
        } catch (MarkedYAMLException e) {
            int line = e.getProblemMark() != null ? e.getProblemMark().getLine() : 0;
            ctx.error(ctx.lineOffset + line, "frontmatter", "invalid YAML: " + firstLine(e.getMessage()));
            return ctx.result(null);
        } catch (YAMLException e) {
            ctx.error(fm.yamlFirstLine(), "frontmatter", "invalid YAML: " + firstLine(e.getMessage()));
            return ctx.result(null);
        }
        if (root != null && !(root instanceof MappingNode)) {
            ctx.errorAt(root, "frontmatter", "must be a YAML mapping");
            return ctx.result(null);
        }

        Fields f = new Fields();
        if (root != null) {
            readFields((MappingNode) root, f, ctx);
        }
        requireFields(language, f, ctx);
        if (!ctx.errors.isEmpty()) {
            return ctx.result(null);
        }
        EntryDocument doc = new EntryDocument(language, f.id, f.type, f.occurredAt, f.precision, f.status, f.privateFlag,
                f.title, f.summary, f.tags, f.cover, f.demo, f.media, fm.body());
        return ctx.result(doc);
    }

    private static void requireFields(Language language, Fields f, Ctx ctx) {
        if (language == Language.ORIGINAL) {
            if (f.type == null) {
                ctx.error(1, "type", "is required");
            }
            if (f.occurredAt == null) {
                ctx.error(1, "occurredAt", "is required");
            }
        }
        if (f.title == null) {
            ctx.error(1, "title", "is required");
        }
    }

    private static final class Fields {
        String id;
        String type;
        String occurredAt;
        String precision;
        String status;
        Boolean privateFlag;
        String title;
        String summary;
        List<TagRef> tags = new ArrayList<>();
        String cover;
        DemoRef demo;
        List<MediaMeta> media = new ArrayList<>();
    }

    private static void readFields(MappingNode root, Fields f, Ctx ctx) {
        for (NodeTuple t : root.getValue()) {
            if (!(t.getKeyNode() instanceof ScalarNode keyNode)) {
                ctx.errorAt(t.getKeyNode(), "frontmatter", "keys must be plain strings");
                continue;
            }
            String key = keyNode.getValue();
            Node v = t.getValueNode();
            switch (key) {
                case "id" -> f.id = ctx.scalar(v, key);
                case "type" -> f.type = ctx.scalar(v, key);
                case "occurredAt" -> f.occurredAt = ctx.scalar(v, key);
                case "precision" -> f.precision = ctx.scalar(v, key);
                case "status" -> f.status = ctx.scalar(v, key);
                case "private" -> f.privateFlag = ctx.bool(v, key);
                case "title" -> f.title = ctx.scalar(v, key);
                case "summary" -> f.summary = ctx.scalar(v, key);
                case "cover" -> f.cover = ctx.scalar(v, key);
                case "tags" -> f.tags = readTags(v, ctx);
                case "demo" -> f.demo = readDemo(v, ctx);
                case "media" -> f.media = readMedia(v, ctx);
                default -> {
                    if (!KNOWN.contains(key)) {
                        ctx.warn(keyNode, "unknown field '" + key + "' ignored");
                    }
                }
            }
        }
    }

    private static List<TagRef> readTags(Node node, Ctx ctx) {
        List<TagRef> out = new ArrayList<>();
        if (isNull(node)) {
            return out;
        }
        if (!(node instanceof SequenceNode seq)) {
            ctx.errorAt(node, "tags", "must be a list");
            return out;
        }
        int i = 0;
        for (Node item : seq.getValue()) {
            String path = "tags[" + i++ + "]";
            if (!(item instanceof MappingNode m)) {
                ctx.errorAt(item, path, "must be a mapping with key and label");
                continue;
            }
            String key = null;
            String label = null;
            for (NodeTuple t : m.getValue()) {
                String k = ctx.keyOf(t, path);
                if ("key".equals(k)) {
                    key = ctx.scalar(t.getValueNode(), path + ".key");
                } else if ("label".equals(k)) {
                    label = ctx.scalar(t.getValueNode(), path + ".label");
                } else if (k != null) {
                    ctx.warn(t.getKeyNode(), "unknown field '" + path + "." + k + "' ignored");
                }
            }
            if (key == null) {
                ctx.errorAt(item, path + ".key", "is required");
            } else {
                out.add(new TagRef(key, label));
            }
        }
        return out;
    }

    private static DemoRef readDemo(Node node, Ctx ctx) {
        if (isNull(node)) {
            return null;
        }
        if (!(node instanceof MappingNode m)) {
            ctx.errorAt(node, "demo", "must be a mapping");
            return null;
        }
        String url = null;
        String screenshot = null;
        for (NodeTuple t : m.getValue()) {
            String k = ctx.keyOf(t, "demo");
            if ("url".equals(k)) {
                url = ctx.scalar(t.getValueNode(), "demo.url");
            } else if ("screenshot".equals(k)) {
                screenshot = ctx.scalar(t.getValueNode(), "demo.screenshot");
            } else if (k != null) {
                ctx.warn(t.getKeyNode(), "unknown field 'demo." + k + "' ignored");
            }
        }
        return new DemoRef(url, screenshot);
    }

    private static List<MediaMeta> readMedia(Node node, Ctx ctx) {
        List<MediaMeta> out = new ArrayList<>();
        if (isNull(node)) {
            return out;
        }
        if (!(node instanceof SequenceNode seq)) {
            ctx.errorAt(node, "media", "must be a list");
            return out;
        }
        int i = 0;
        for (Node item : seq.getValue()) {
            String path = "media[" + i++ + "]";
            if (!(item instanceof MappingNode m)) {
                ctx.errorAt(item, path, "must be a mapping");
                continue;
            }
            String id = null, bucket = null, ext = null, mime = null, type = null;
            String originalName = null, uploadedAt = null, caption = null;
            Integer width = null, height = null;
            Long bytes = null;
            for (NodeTuple t : m.getValue()) {
                String k = ctx.keyOf(t, path);
                if (k == null) {
                    continue;
                }
                Node v = t.getValueNode();
                String p = path + "." + k;
                switch (k) {
                    case "id" -> id = ctx.scalar(v, p);
                    case "bucket" -> bucket = ctx.scalar(v, p);
                    case "ext" -> ext = ctx.scalar(v, p);
                    case "mime" -> mime = ctx.scalar(v, p);
                    case "type" -> type = ctx.scalar(v, p);
                    case "width" -> width = ctx.smallInt(v, p);
                    case "height" -> height = ctx.smallInt(v, p);
                    case "bytes" -> bytes = ctx.integer(v, p);
                    case "originalName" -> originalName = ctx.scalar(v, p);
                    case "uploadedAt" -> uploadedAt = ctx.scalar(v, p);
                    case "caption" -> caption = ctx.scalar(v, p);
                    default -> ctx.warn(t.getKeyNode(), "unknown field '" + p + "' ignored");
                }
            }
            if (id == null) {
                ctx.errorAt(item, path + ".id", "is required");
            } else {
                out.add(new MediaMeta(id, bucket, ext, mime, type, width, height, bytes, originalName,
                        uploadedAt, caption));
            }
        }
        return out;
    }

    private static boolean isNull(Node n) {
        return n instanceof ScalarNode && n.getTag() == Tag.NULL;
    }

    private static String firstLine(String s) {
        if (s == null) {
            return "";
        }
        int nl = s.indexOf('\n');
        return nl < 0 ? s : s.substring(0, nl);
    }

    /** 解析过程中累积错误与警告,并把 YAML 行号换算为文件行号。 */
    private static final class Ctx {
        final String file;
        final List<DocumentError> errors = new ArrayList<>();
        final List<String> warnings = new ArrayList<>();
        final Set<String> seenErrors = new HashSet<>();
        int lineOffset = 2;

        Ctx(String file) {
            this.file = file;
        }

        ParseResult result(EntryDocument doc) {
            return new ParseResult(errors.isEmpty() ? doc : null, errors, warnings);
        }

        void error(int line, String field, String message) {
            if (seenErrors.add(line + "|" + field + "|" + message)) {
                errors.add(new DocumentError(file, line, field, message));
            }
        }

        void errorAt(Node node, String field, String message) {
            error(lineOffset + node.getStartMark().getLine(), field, message);
        }

        void warn(Node node, String message) {
            warnings.add(file + ":" + (lineOffset + node.getStartMark().getLine()) + ": " + message);
        }

        String keyOf(NodeTuple t, String parentPath) {
            if (t.getKeyNode() instanceof ScalarNode s) {
                return s.getValue();
            }
            errorAt(t.getKeyNode(), parentPath, "keys must be plain strings");
            return null;
        }

        /** 读取标量文本;YAML null 返回 null;非标量报错。 */
        String scalar(Node node, String field) {
            if (isNull(node)) {
                return null;
            }
            if (node instanceof ScalarNode s) {
                return s.getValue();
            }
            errorAt(node, field, "must be a scalar value");
            return null;
        }

        Boolean bool(Node node, String field) {
            String s = scalar(node, field);
            if (s == null) {
                return null;
            }
            if (s.equals("true")) {
                return Boolean.TRUE;
            }
            if (s.equals("false")) {
                return Boolean.FALSE;
            }
            errorAt(node, field, "must be true or false");
            return null;
        }

        Integer smallInt(Node node, String field) {
            Long n = integer(node, field);
            if (n == null) {
                return null;
            }
            if (n < Integer.MIN_VALUE || n > Integer.MAX_VALUE) {
                errorAt(node, field, "is out of range");
                return null;
            }
            return n.intValue();
        }

        Long integer(Node node, String field) {
            String s = scalar(node, field);
            if (s == null) {
                return null;
            }
            try {
                return Long.parseLong(s);
            } catch (NumberFormatException e) {
                errorAt(node, field, "must be an integer");
                return null;
            }
        }
    }
}
