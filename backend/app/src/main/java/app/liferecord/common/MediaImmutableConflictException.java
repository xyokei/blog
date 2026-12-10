package app.liferecord.common;

/** PUT 携带已存在的 media_id,但 bucket、ext 或 uploaded_at 与既有记录不同,映射为 409。 */
public class MediaImmutableConflictException extends RuntimeException {
    public MediaImmutableConflictException(String mediaId) {
        super("media " + mediaId + " already exists with different immutable fields");
    }
}
