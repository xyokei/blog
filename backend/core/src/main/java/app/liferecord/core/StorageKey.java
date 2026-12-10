package app.liferecord.core;

import java.time.ZoneOffset;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 对象存储 key:{@code yyyy/MM/<ULID>.<小写ext>}。由 Media_ID 与 Uploaded_At 派生,不含原始文件名。
 */
public record StorageKey(String value) {

    public static final String FIELD = "storageKey";

    private static final Pattern EXT = Pattern.compile("^[a-z0-9]{1,10}$");
    private static final Pattern KEY = Pattern.compile("^(\\d{4})/(\\d{2})/([^./]{26})\\.([a-z0-9]{1,10})$");

    /** {@link #parse} 的结果。 */
    public record Parts(int year, int month, Ulid mediaId, String extension) {
    }

    public static Result<StorageKey> of(Ulid mediaId, UploadedAt uploadedAt, String extension) {
        Objects.requireNonNull(mediaId, "mediaId");
        Objects.requireNonNull(uploadedAt, "uploadedAt");
        if (extension == null) {
            return Result.err("extension", "must not be null");
        }
        String ext = AllowedExtensions.normalize(extension);
        if (!EXT.matcher(ext).matches()) {
            return Result.err("extension", "must be 1-10 lowercase letters or digits");
        }
        var t = uploadedAt.instant().atOffset(ZoneOffset.UTC);
        String key = String.format("%04d/%02d/%s.%s", t.getYear(), t.getMonthValue(), mediaId.value(), ext);
        return Result.ok(new StorageKey(key));
    }

    /** 逆向解析出年、月、Media_ID 与扩展名。 */
    public static Result<Parts> parse(String key) {
        if (key == null) {
            return Result.err(FIELD, "must not be null");
        }
        Matcher m = KEY.matcher(key);
        if (!m.matches()) {
            return Result.err(FIELD, "must match yyyy/MM/<ULID>.<ext>");
        }
        int month = Integer.parseInt(m.group(2));
        if (month < 1 || month > 12) {
            return Result.err(FIELD, "month must be 01-12");
        }
        Result<Ulid> ulid = Ulid.parse(m.group(3));
        if (ulid instanceof Result.Err<Ulid>) {
            return Result.err(FIELD, "contains an invalid ULID");
        }
        return Result.ok(new Parts(Integer.parseInt(m.group(1)), month, ulid.orElseThrow(), m.group(4)));
    }

    @Override
    public String toString() {
        return value;
    }
}
