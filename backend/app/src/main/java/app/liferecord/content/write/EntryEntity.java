package app.liferecord.content.write;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;

/** 对应表 entries。 */
@TableName("entries")
public class EntryEntity {
    @TableId(type = IdType.AUTO)
    public Long id;
    public String uid;
    public String slug;
    public String entryType;
    public LocalDateTime occurredAt;
    public String datePrecision;
    public String status;
    public String visibility;
    public String originalLanguage;
    public String demoUrl;
    public String coverMediaId;
    public String contentHash;
    public LocalDateTime createdAt;
    public LocalDateTime publishedAt;
    public LocalDateTime updatedAt;
}
