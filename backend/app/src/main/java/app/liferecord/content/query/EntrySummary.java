package app.liferecord.content.query;

import java.util.List;

/**
 * 列表项。{@code lang} 是实际返回的语言;请求的语言不存在时回退原文并带 {@code fallback=true}。
 * {@code occurredAt} 按 {@code datePrecision} 输出为 YYYY、YYYY-MM 或 YYYY-MM-DD。
 * {@code cover} 取封面;没有封面时(如 demo)取截图。{@code demoUrl} 仅 demo 类型有值。
 */
public record EntrySummary(String slug, String type, String occurredAt, String datePrecision, String status,
                           String visibility, String lang, boolean fallback, String title, String summary,
                           List<TagView> tags, MediaView cover, String demoUrl) {

    boolean hasSignedUrl() {
        return cover != null && cover.urlExpiresAt() != null;
    }
}
