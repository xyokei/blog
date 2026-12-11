package app.liferecord.content.query;

import app.liferecord.content.visibility.EntryFilter;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** SQL 在同名 XML 中,只使用 #{} 参数化。每个方法的第一个参数都是 {@link EntryFilter}。 */
@Mapper
public interface EntryQueryMapper {

    EntryRow findBySlug(@Param("filter") EntryFilter filter, @Param("slug") String slug);

    List<EntryRow> timeline(@Param("filter") EntryFilter filter, @Param("type") String type,
                            @Param("upper") LocalDateTime upper, @Param("curT") LocalDateTime curT,
                            @Param("curS") String curS, @Param("limit") int limit);

    List<EntryRow> byTag(@Param("filter") EntryFilter filter, @Param("tagKey") String tagKey,
                         @Param("type") String type, @Param("upper") LocalDateTime upper,
                         @Param("curT") LocalDateTime curT, @Param("curS") String curS,
                         @Param("limit") int limit);

    List<TagCount> tagCounts(@Param("filter") EntryFilter filter);
}
