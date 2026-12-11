package app.liferecord.media;

import app.liferecord.content.visibility.EntryFilter;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface MediaQueryMapper {

    /** 只返回至少被一个对该范围可见的 Entry 引用的媒体。 */
    MediaEntity findVisible(@Param("filter") EntryFilter filter, @Param("mediaId") String mediaId);
}
