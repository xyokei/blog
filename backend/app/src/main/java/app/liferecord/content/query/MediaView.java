package app.liferecord.content.query;

import java.time.Instant;

/**
 * 响应中的一个媒体。{@code urlExpiresAt} 非空表示 {@code url} 是有时效的 Signed_URL,
 * 含此类媒体的响应不入缓存,并带 {@code Cache-Control: private, no-store}。
 */
public record MediaView(String id, String type, String url, Instant urlExpiresAt, Integer width, Integer height,
                        String mime, String originalName, String caption, String role) {
}
