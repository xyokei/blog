package app.liferecord.tag;

import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;

/** 对应表 tag_labels。 */
@TableName("tag_labels")
public class TagLabelEntity {
    public String tagKey;
    public String lang;
    public String label;
}
