package app.liferecord.core;

import java.time.Instant;
import java.util.Objects;
import java.util.random.RandomGenerator;

/**
 * 同一时刻生成的 Media_ID 与 Uploaded_At。两者互为冗余记录,
 * Media_ID 不由文件内容、文件名或哈希推导。
 */
public record MediaIdentity(Ulid mediaId, UploadedAt uploadedAt) {

    public MediaIdentity {
        Objects.requireNonNull(mediaId, "mediaId");
        Objects.requireNonNull(uploadedAt, "uploadedAt");
    }

    public static MediaIdentity generate(Instant at) {
        return new MediaIdentity(Ulid.generate(at), UploadedAt.truncate(at));
    }

    public static MediaIdentity generate(Instant at, RandomGenerator random) {
        return new MediaIdentity(Ulid.generate(at, random), UploadedAt.truncate(at));
    }

    /** 校验 ULID 内嵌毫秒时间戳截断到秒后与 uploadedAt 一致(ND1)。 */
    public static Result<MediaIdentity> check(Ulid mediaId, UploadedAt uploadedAt) {
        UploadedAt fromUlid = UploadedAt.truncate(mediaId.timestamp());
        if (!fromUlid.equals(uploadedAt)) {
            return Result.err(UploadedAt.FIELD, "does not match the timestamp embedded in mediaId");
        }
        return Result.ok(new MediaIdentity(mediaId, uploadedAt));
    }
}
