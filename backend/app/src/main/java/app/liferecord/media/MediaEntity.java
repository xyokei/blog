package app.liferecord.media;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;

/** 对应表 media。 */
@TableName("media")
public class MediaEntity {
    @TableId(type = IdType.INPUT)
    public String mediaId;
    public String bucket;
    public String ext;
    public String mimeType;
    public String mediaType;
    public Integer width;
    public Integer height;
    public Long bytes;
    public String originalFilename;
    public LocalDateTime uploadedAt;
}
