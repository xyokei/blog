package app.liferecord.tag;

import app.liferecord.auth.Principal;
import app.liferecord.common.cache.CacheCategory;
import app.liferecord.common.cache.ScopedCache;
import app.liferecord.common.web.Params;
import app.liferecord.content.query.EntryQueryRepository;
import app.liferecord.content.query.TagCount;
import app.liferecord.content.visibility.EntryFilter;
import app.liferecord.content.visibility.VisibilityPolicy;
import app.liferecord.core.Language;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/** Tag 列表。计数只统计当前主体可见且已发布的 Entry,计数为 0 的 Tag 不返回。 */
@Service
public class TagService {

    /** {@code label} 为当前语言的显示名,缺失时回退原文语言,再回退 key。 */
    public record TagItem(String key, String label, long count) {
    }

    private final EntryQueryRepository repository;
    private final TagLabelMapper labels;
    private final VisibilityPolicy policy;
    private final ScopedCache cache;

    public TagService(EntryQueryRepository repository, TagLabelMapper labels, VisibilityPolicy policy,
                      ScopedCache cache) {
        this.repository = repository;
        this.labels = labels;
        this.policy = policy;
        this.cache = cache;
    }

    public List<TagItem> list(Principal principal, String lang) {
        Language language = Params.lang(lang);
        EntryFilter filter = policy.filterFor(principal);
        return cache.get(CacheCategory.TAG_COUNTS, filter.scope().name(), "tags?lang=" + language.code(), () -> {
            List<TagCount> counts = repository.tagCounts(filter);
            if (counts.isEmpty()) {
                return List.<TagItem>of();
            }
            Map<String, Map<String, String>> byKey = new HashMap<>();
            for (TagLabelEntity l : labels.selectList(new QueryWrapper<TagLabelEntity>()
                    .in("tag_key", counts.stream().map(TagCount::tagKey).toList()))) {
                byKey.computeIfAbsent(l.tagKey, k -> new HashMap<>()).put(l.lang, l.label);
            }
            return counts.stream().map(c -> {
                Map<String, String> m = byKey.getOrDefault(c.tagKey(), Map.of());
                String label = m.get(language.code());
                if (label == null) {
                    label = m.get(Language.ORIGINAL.code());
                }
                return new TagItem(c.tagKey(), label == null ? c.tagKey() : label, c.count());
            }).toList();
        });
    }
}
