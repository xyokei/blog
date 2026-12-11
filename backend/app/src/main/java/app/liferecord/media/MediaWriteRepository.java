package app.liferecord.media;

import app.liferecord.common.MediaImmutableConflictException;
import app.liferecord.core.EntryPayload;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Repository;

/**
 * media 表与 Entry 的媒体关联的写入。必须在调用方的事务中使用。
 * 这里刻意没有删除 media 行的方法,也不接触对象存储。
 */
@Repository
public class MediaWriteRepository {

    private final MediaMapper media;
    private final EntryMediaMapper entryMedia;
    private final EntryMediaCaptionMapper captions;

    public MediaWriteRepository(MediaMapper media, EntryMediaMapper entryMedia, EntryMediaCaptionMapper captions) {
        this.media = media;
        this.entryMedia = entryMedia;
        this.captions = captions;
    }

    /**
     * 新增或更新 media 行。{@code bucket}、{@code ext}、{@code uploaded_at} 决定 Storage_Key,不可变:
     * 与既有记录不同时抛出 {@link MediaImmutableConflictException}。宽高、字节数、原始文件名和 MIME 允许更新。
     */
    public void upsert(EntryPayload.MediaItem item, LocalDateTime uploadedAt) {
        MediaEntity existing = media.selectOne(new QueryWrapper<MediaEntity>()
                .eq("media_id", item.id()).last("FOR UPDATE"));
        if (existing == null) {
            MediaEntity e = new MediaEntity();
            e.mediaId = item.id();
            e.bucket = item.bucket();
            e.ext = item.ext();
            e.mimeType = item.mime();
            e.mediaType = item.type();
            e.width = item.width();
            e.height = item.height();
            e.bytes = item.bytes();
            e.originalFilename = item.originalName();
            e.uploadedAt = uploadedAt;
            media.insert(e);
            return;
        }
        if (!existing.bucket.equals(item.bucket()) || !existing.ext.equals(item.ext())
                || !existing.uploadedAt.equals(uploadedAt)) {
            throw new MediaImmutableConflictException(item.id());
        }
        UpdateWrapper<MediaEntity> u = new UpdateWrapper<MediaEntity>()
                .eq("media_id", item.id())
                .set("mime_type", item.mime())
                .set("media_type", item.type())
                .set("bytes", item.bytes())
                .set("original_filename", item.originalName());
        if (item.width() == null) {
            u.setSql("width = NULL");
        } else {
            u.set("width", item.width());
        }
        if (item.height() == null) {
            u.setSql("height = NULL");
        } else {
            u.set("height", item.height());
        }
        media.update(null, u);
    }

    /**
     * 用请求中的媒体整体替换该 Entry 的关联和 caption。只删除关联行(caption 经外键级联删除),
     * 不删除 media 行。
     */
    public void replaceEntryMedia(long entryId, List<EntryPayload.MediaItem> items, List<String> roles) {
        entryMedia.delete(new QueryWrapper<EntryMediaEntity>().eq("entry_id", entryId));
        for (int i = 0; i < items.size(); i++) {
            EntryPayload.MediaItem item = items.get(i);
            EntryMediaEntity link = new EntryMediaEntity();
            link.entryId = entryId;
            link.mediaId = item.id();
            link.position = i;
            link.role = roles.get(i);
            entryMedia.insert(link);
            for (Map.Entry<String, String> c : item.captions().entrySet()) {
                EntryMediaCaptionEntity cap = new EntryMediaCaptionEntity();
                cap.entryId = entryId;
                cap.mediaId = item.id();
                cap.lang = c.getKey();
                cap.caption = c.getValue().strip();
                captions.insert(cap);
            }
        }
    }
}
