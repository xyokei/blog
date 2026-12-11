package app.liferecord.media;

import app.liferecord.auth.Principal;
import app.liferecord.auth.Principals;
import app.liferecord.common.ValidationException;
import app.liferecord.content.visibility.VisibilityPolicy;
import app.liferecord.core.Ulid;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class MediaService {

    public static final int DEFAULT_LIMIT = 100;
    public static final int MAX_LIMIT = 500;

    /** media verify 使用的一行。storageKey 是计算值,不是存储的列。 */
    public record MediaRecord(String mediaId, String bucket, String storageKey) {
    }

    /** {@code nextCursor} 为空表示已经是最后一页。 */
    public record MediaPage(List<MediaRecord> items, String nextCursor) {
    }

    private final MediaMapper mediaMapper;
    private final MediaQueryMapper queryMapper;
    private final MediaUrlResolver resolver;
    private final VisibilityPolicy policy;

    public MediaService(MediaMapper mediaMapper, MediaQueryMapper queryMapper, MediaUrlResolver resolver,
                        VisibilityPolicy policy) {
        this.mediaMapper = mediaMapper;
        this.queryMapper = queryMapper;
        this.resolver = resolver;
        this.policy = policy;
    }

    /**
     * 单个媒体的地址。不存在、当前主体不可见、私有媒体而主体不能签名,三种情况都返回空,
     * 由调用方统一回 404。
     */
    public Optional<ResolvedUrl> urlFor(Principal principal, String mediaId) {
        if (Ulid.parse(mediaId) instanceof app.liferecord.core.Result.Err<Ulid>) {
            return Optional.empty();
        }
        MediaEntity m = queryMapper.findVisible(policy.filterFor(principal), mediaId);
        if (m == null) {
            return Optional.empty();
        }
        return resolver.resolve(m, Principals.canSignPrivateMedia(principal));
    }

    /** 按 media_id 升序分页列出全部媒体记录(Owner / Publish_Token)。cursor 为上一页最后一个 media_id。 */
    public MediaPage list(String cursor, Integer limit) {
        int size = limit == null ? DEFAULT_LIMIT : limit;
        if (size < 1) {
            throw new ValidationException("limit", "must be a positive integer");
        }
        size = Math.min(size, MAX_LIMIT);
        QueryWrapper<MediaEntity> q = new QueryWrapper<MediaEntity>().orderByAsc("media_id");
        if (cursor != null) {
            if (Ulid.parse(cursor) instanceof app.liferecord.core.Result.Err<Ulid>) {
                throw new ValidationException("cursor", "is not a valid cursor");
            }
            q.gt("media_id", cursor);
        }
        q.last("LIMIT " + (size + 1));
        List<MediaEntity> rows = mediaMapper.selectList(q);
        boolean more = rows.size() > size;
        List<MediaEntity> page = more ? rows.subList(0, size) : rows;
        List<MediaRecord> items = page.stream()
                .map(m -> new MediaRecord(m.mediaId, m.bucket, resolver.storageKey(m).value()))
                .toList();
        return new MediaPage(items, more ? page.get(page.size() - 1).mediaId : null);
    }
}
