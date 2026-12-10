package app.liferecord.search;

import app.liferecord.content.query.EntryRow;
import app.liferecord.content.visibility.EntryFilter;
import app.liferecord.core.TimelineQuery;
import java.util.List;

/** 可替换为 FULLTEXT 实现,API 不变。排序与游标和 Timeline 相同。 */
public interface SearchRepository {

    /** 返回至多 {@code q.limit() + 1} 行。关键词只匹配 zh 版本的标题、摘要和正文。 */
    List<EntryRow> search(EntryFilter filter, String keywordZh, TimelineQuery q);
}
