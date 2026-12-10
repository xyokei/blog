package app.liferecord.media;

import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;

/** 对应表 entry_media_captions。 */
@TableName("entry_media_captions")
public class EntryMediaCaptionEntity {
    public Long entryId;
    public String mediaId;
    public String lang;
    public String caption;
}
