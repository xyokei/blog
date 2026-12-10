package app.liferecord.content.write;

import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;

/** 对应表 entry_translations。 */
@TableName("entry_translations")
public class EntryTranslationEntity {
    public Long entryId;
    public String lang;
    public String title;
    public String summary;
    public String bodyMd;
}
