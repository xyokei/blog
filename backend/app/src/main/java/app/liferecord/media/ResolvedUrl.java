package app.liferecord.media;

import java.time.Instant;

/** 可直接给浏览器使用的媒体地址。{@code expiresAt} 非空表示这是有时效的 Signed_URL。 */
public record ResolvedUrl(String url, Instant expiresAt) {

    public boolean signed() {
        return expiresAt != null;
    }
}
