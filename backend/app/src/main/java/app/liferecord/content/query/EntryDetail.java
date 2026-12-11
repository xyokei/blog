package app.liferecord.content.query;

import java.util.List;

public record EntryDetail(String slug, String type, String occurredAt, String datePrecision, String status,
                          String visibility, String lang, boolean fallback, List<String> availableLanguages,
                          String title, String summary, String body, List<TagView> tags, MediaView cover,
                          List<MediaView> media, DemoView demo, String publishedAt) {

    public boolean hasSignedUrl() {
        return (cover != null && cover.urlExpiresAt() != null)
                || media.stream().anyMatch(m -> m.urlExpiresAt() != null)
                || (demo != null && demo.screenshot() != null && demo.screenshot().urlExpiresAt() != null);
    }
}
