package app.liferecord.tag;

import app.liferecord.core.EntryPayload;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Repository;

/** Tag、Tag_Label 与 Entry 的 Tag 关联的写入。必须在调用方的事务中使用。 */
@Repository
public class TagWriteRepository {

    private final TagMapper tags;
    private final TagLabelMapper labels;
    private final EntryTagMapper entryTags;

    public TagWriteRepository(TagMapper tags, TagLabelMapper labels, EntryTagMapper entryTags) {
        this.tags = tags;
        this.labels = labels;
        this.entryTags = entryTags;
    }

    /**
     * 创建不存在的 Tag,并写入或更新各语言的 Label。Label 只会被新增或更新,不会因为某个 Entry 没有带它而删除
     * (Tag 与 Label 被多个 Entry 共享)。
     */
    public void upsertTags(List<EntryPayload.Tag> payloadTags, LocalDateTime now) {
        for (EntryPayload.Tag t : payloadTags) {
            if (tags.selectById(t.key()) == null) {
                TagEntity e = new TagEntity();
                e.tagKey = t.key();
                e.createdAt = now;
                tags.insert(e);
            }
            for (Map.Entry<String, String> l : t.labels().entrySet()) {
                upsertLabel(t.key(), l.getKey(), l.getValue().strip());
            }
        }
    }

    private void upsertLabel(String tagKey, String lang, String label) {
        TagLabelEntity existing = labels.selectOne(new QueryWrapper<TagLabelEntity>()
                .eq("tag_key", tagKey).eq("lang", lang));
        if (existing == null) {
            TagLabelEntity e = new TagLabelEntity();
            e.tagKey = tagKey;
            e.lang = lang;
            e.label = label;
            labels.insert(e);
        } else if (!label.equals(existing.label)) {
            labels.update(null, new UpdateWrapper<TagLabelEntity>()
                    .eq("tag_key", tagKey).eq("lang", lang).set("label", label));
        }
    }

    /** 用请求中的 Tag 整体替换该 Entry 的 Tag 关联。 */
    public void replaceEntryTags(long entryId, List<EntryPayload.Tag> payloadTags) {
        entryTags.delete(new QueryWrapper<EntryTagEntity>().eq("entry_id", entryId));
        Set<String> keys = new LinkedHashSet<>();
        payloadTags.forEach(t -> keys.add(t.key()));
        for (String key : keys) {
            EntryTagEntity e = new EntryTagEntity();
            e.entryId = entryId;
            e.tagKey = key;
            entryTags.insert(e);
        }
    }
}
