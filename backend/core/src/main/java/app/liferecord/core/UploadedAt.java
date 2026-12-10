package app.liferecord.core;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/** 媒体上传时间,UTC,精确到秒。 */
public record UploadedAt(Instant instant) {

    public static final String FIELD = "uploadedAt";

    public UploadedAt {
        Objects.requireNonNull(instant, "instant");
        if (instant.getNano() != 0) {
            throw new IllegalArgumentException("UploadedAt must be truncated to seconds");
        }
    }

    /** 截断到秒。 */
    public static UploadedAt truncate(Instant instant) {
        return new UploadedAt(instant.truncatedTo(ChronoUnit.SECONDS));
    }

    /** 解析 ISO-8601 UTC 时间(如 2024-05-01T12:00:00Z),不接受带小数秒的值。 */
    public static Result<UploadedAt> parse(String raw) {
        if (raw == null) {
            return Result.err(FIELD, "must not be null");
        }
        try {
            Instant i = Instant.parse(raw);
            if (i.getNano() != 0) {
                return Result.err(FIELD, "must be precise to the second");
            }
            return Result.ok(new UploadedAt(i));
        } catch (DateTimeParseException e) {
            return Result.err(FIELD, "must be an ISO-8601 UTC timestamp");
        }
    }

    @Override
    public String toString() {
        return instant.toString();
    }
}
