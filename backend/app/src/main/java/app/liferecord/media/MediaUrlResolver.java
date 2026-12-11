package app.liferecord.media;

import app.liferecord.common.config.MediaProperties;
import app.liferecord.core.StorageKey;
import app.liferecord.core.Ulid;
import app.liferecord.core.UploadedAt;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * 由数据库中的 (media_id, uploaded_at, ext) 计算 Storage_Key 和完整 URL。
 * 数据库不保存域名或完整 URL,更换 Media_Domain 不需要改库。
 */
@Component
public class MediaUrlResolver {

    private final MediaStorage storage;
    private final MediaProperties props;
    private final Clock clock;

    public MediaUrlResolver(MediaStorage storage, MediaProperties props, Clock clock) {
        this.storage = storage;
        this.props = props;
        this.clock = clock;
    }

    public StorageKey storageKey(MediaEntity m) {
        return StorageKey.of(new Ulid(m.mediaId),
                UploadedAt.truncate(m.uploadedAt.toInstant(ZoneOffset.UTC)), m.ext).orElseThrow();
    }

    /**
     * 公开媒体返回 CDN 地址;私有媒体只在 {@code maySign} 为 true 时签发有效期固定的 Signed_URL,
     * 否则返回空。
     */
    public Optional<ResolvedUrl> resolve(MediaEntity m, boolean maySign) {
        StorageKey key = storageKey(m);
        if ("public".equals(m.bucket)) {
            return Optional.of(new ResolvedUrl(storage.publicUrl(key).toString(), null));
        }
        if (!maySign) {
            return Optional.empty();
        }
        var ttl = props.signedUrlTtl();
        return Optional.of(new ResolvedUrl(storage.signedUrl(key, ttl).toString(), clock.instant().plus(ttl)));
    }
}
