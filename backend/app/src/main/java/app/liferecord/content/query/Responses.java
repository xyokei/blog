package app.liferecord.content.query;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;

final class Responses {

    private Responses() {
    }

    /** 分页响应随登录状态变化,所以带 Vary: Authorization;含 Signed_URL 时不允许缓存。 */
    static ResponseEntity<PageResponse<EntrySummary>> page(PageResponse<EntrySummary> page) {
        ResponseEntity.BodyBuilder b = ResponseEntity.ok().header("Vary", "Authorization");
        if (page.hasSignedUrl()) {
            b.cacheControl(CacheControl.noStore().cachePrivate());
        }
        return b.body(page);
    }
}
