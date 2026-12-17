package app.liferecord.core;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import tools.jackson.databind.json.JsonMapper;

/**
 * 把 {@link EntryPayload} 规范化为确定的 JSON 并计算 SHA-256({@code content_hash},不含任何时间戳)。
 * <ul>
 *   <li>所有对象的键按字典序排列。</li>
 *   <li>tags 按 key 排序;labels、captions、translations 按语言码排序。</li>
 *   <li>media 保持原有顺序(顺序决定展示位置,见 entry_media.position)。</li>
 *   <li>标题、摘要、说明去掉首尾空白;正文统一换行为 LF 并去掉结尾空白。</li>
 *   <li>occurredAt 输出为规范化后的日期文本。</li>
 * </ul>
 * 调用方应先用 {@link EntryValidator} 校验。
 */
public final class EntryCanonicalizer {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private EntryCanonicalizer() {
    }

    public static String canonicalJson(EntryPayload p) {
        return MAPPER.writeValueAsString(toTree(p));
    }

    public static String contentHash(EntryPayload p) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonicalJson(p).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Map<String, Object> toTree(EntryPayload p) {
        Map<String, Object> root = new TreeMap<>();
        put(root, "id", p.id());
        put(root, "slug", p.slug());
        put(root, "type", p.type());
        put(root, "occurredAt", normalizeOccurredAt(p));
        put(root, "precision", p.precision());
        put(root, "status", p.status());
        put(root, "visibility", p.visibility());
        put(root, "originalLanguage", p.originalLanguage());
        put(root, "cover", p.cover());

        Map<String, Object> translations = new TreeMap<>();
        for (Map.Entry<String, EntryPayload.Translation> e : p.translations().entrySet()) {
            EntryPayload.Translation t = e.getValue();
            if (t == null) {
                continue;
            }
            Map<String, Object> m = new TreeMap<>();
            put(m, "title", trim(t.title()));
            put(m, "summary", trim(t.summary()));
            put(m, "body", normalizeBody(t.body()));
            translations.put(e.getKey(), m);
        }
        root.put("translations", translations);

        List<EntryPayload.Tag> tags = new ArrayList<>();
        for (EntryPayload.Tag t : p.tags()) {
            if (t != null) {
                tags.add(t);
            }
        }
        tags.sort(Comparator.comparing(t -> t.key() == null ? "" : t.key()));
        List<Object> tagList = new ArrayList<>();
        for (EntryPayload.Tag t : tags) {
            Map<String, Object> m = new TreeMap<>();
            put(m, "key", t.key());
            m.put("labels", trimValues(t.labels()));
            tagList.add(m);
        }
        root.put("tags", tagList);

        List<Object> mediaList = new ArrayList<>();
        for (EntryPayload.MediaItem i : p.media()) {
            if (i == null) {
                continue;
            }
            Map<String, Object> m = new TreeMap<>();
            put(m, "id", i.id());
            put(m, "bucket", i.bucket());
            put(m, "ext", i.ext());
            put(m, "mime", i.mime());
            put(m, "type", i.type());
            put(m, "width", i.width());
            put(m, "height", i.height());
            put(m, "bytes", i.bytes());
            put(m, "originalName", i.originalName());
            put(m, "uploadedAt", i.uploadedAt());
            put(m, "role", i.role());
            m.put("captions", trimValues(i.captions()));
            mediaList.add(m);
        }
        root.put("media", mediaList);

        if (p.demo() != null) {
            Map<String, Object> d = new TreeMap<>();
            put(d, "url", trim(p.demo().url()));
            put(d, "screenshot", p.demo().screenshot());
            root.put("demo", d);
        }
        return root;
    }

    private static String normalizeOccurredAt(EntryPayload p) {
        if (p.occurredAt() == null) {
            return null;
        }
        Result<OccurredAt> r = OccurredAt.parse(p.occurredAt(), p.precision());
        return r instanceof Result.Ok<OccurredAt> ok ? ok.value().format() : p.occurredAt();
    }

    private static Map<String, Object> trimValues(Map<String, String> in) {
        Map<String, Object> out = new TreeMap<>();
        for (Map.Entry<String, String> e : in.entrySet()) {
            put(out, e.getKey(), trim(e.getValue()));
        }
        return out;
    }

    private static void put(Map<String, Object> m, String key, Object value) {
        if (value != null) {
            m.put(key, value);
        }
    }

    private static String trim(String s) {
        return s == null ? null : s.strip();
    }

    private static String normalizeBody(String s) {
        return s == null ? null : s.replace("\r\n", "\n").replace('\r', '\n').stripTrailing();
    }
}
