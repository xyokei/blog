package app.liferecord.media;

import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;

/** 对应表 entry_media。 */
@TableName("entry_media")
public class EntryMediaEntity {
    public Long entryId;
    public String mediaId;
    public Integer position;
    public String role;
}
