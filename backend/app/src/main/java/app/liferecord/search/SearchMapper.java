package app.liferecord.search;

import app.liferecord.content.query.EntryRow;
import app.liferecord.content.visibility.EntryFilter;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface SearchMapper {

    List<EntryRow> search(@Param("filter") EntryFilter filter, @Param("pattern") String pattern,
                          @Param("upper") LocalDateTime upper, @Param("curT") LocalDateTime curT,
                          @Param("curS") String curS, @Param("limit") int limit);
}
