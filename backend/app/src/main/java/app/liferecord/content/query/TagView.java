package app.liferecord.content.query;

/** Tag 及其当前语言的显示名(缺失时回退原文,再回退 key)。 */
public record TagView(String key, String label) {
}
