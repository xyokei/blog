package app.liferecord.tag;

import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;

/** 对应表 entry_tags。 */
@TableName("entry_tags")
public class EntryTagEntity {
    public Long entryId;
    public String tagKey;
}
