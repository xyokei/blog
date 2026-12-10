package app.liferecord.content.query;

/** Tag 及其对某个访问范围可见的已发布 Entry 数量。 */
public record TagCount(String tagKey, long count) {
}
