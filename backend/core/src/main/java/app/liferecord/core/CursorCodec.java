package app.liferecord.core;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 游标编解码:{@code base64url(JSON {"v":1,"t":<epoch秒>,"s":"<slug>"})},不带填充。
 * 解码失败一律返回校验错误,供上层映射为 400。
 */
public final class CursorCodec {

    public static final String FIELD = "cursor";
    public static final int VERSION = 1;

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private CursorCodec() {
    }

    public static String encode(Cursor cursor) {
        String json = "{\"v\":" + VERSION
                + ",\"t\":" + cursor.occurredAt().getEpochSecond()
                + ",\"s\":" + MAPPER.writeValueAsString(cursor.slug().value()) + "}";
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }

    public static Result<Cursor> decode(String raw) {
        if (raw == null || raw.isEmpty()) {
            return Result.err(FIELD, "must not be empty");
        }
        byte[] bytes;
        try {
            bytes = Base64.getUrlDecoder().decode(raw);
        } catch (IllegalArgumentException e) {
            return Result.err(FIELD, "is not valid base64url");
        }
        JsonNode node;
        try {
            node = MAPPER.readTree(new String(bytes, StandardCharsets.UTF_8));
        } catch (JacksonException e) {
            return Result.err(FIELD, "is not valid JSON");
        }
        if (node == null || !node.isObject()) {
            return Result.err(FIELD, "must be a JSON object");
        }
        JsonNode v = node.get("v");
        if (v == null || !v.isIntegralNumber()) {
            return Result.err(FIELD, "field v is missing or not an integer");
        }
        if (v.intValue() != VERSION || !v.canConvertToInt()) {
            return Result.err(FIELD, "unsupported version");
        }
        JsonNode t = node.get("t");
        if (t == null || !t.isIntegralNumber() || !t.canConvertToLong()) {
            return Result.err(FIELD, "field t is missing or not an integer");
        }
        JsonNode s = node.get("s");
        if (s == null || !s.isString()) {
            return Result.err(FIELD, "field s is missing or not a string");
        }
        Result<Slug> slug = Slug.parse(s.stringValue());
        if (slug instanceof Result.Err<Slug>) {
            return Result.err(FIELD, "field s is not a valid slug");
        }
        try {
            return Result.ok(new Cursor(Instant.ofEpochSecond(t.longValue()), slug.orElseThrow()));
        } catch (java.time.DateTimeException e) {
            return Result.err(FIELD, "field t is out of range");
        }
    }
}
