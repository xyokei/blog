package app.liferecord.tag;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;

/** 对应表 tags。 */
@TableName("tags")
public class TagEntity {
    @TableId(type = IdType.INPUT)
    public String tagKey;
    public LocalDateTime createdAt;
}
