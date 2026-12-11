package app.liferecord.content.query;

import java.util.List;

/** 分页响应。{@code nextCursor} 为 null 表示没有更多数据。 */
public record PageResponse<T>(List<T> items, String nextCursor) {

    boolean hasSignedUrl() {
        return items.stream().anyMatch(i -> i instanceof EntrySummary s && s.hasSignedUrl());
    }
}
