package app.liferecord.media;

import app.liferecord.auth.PrincipalResolver;
import app.liferecord.common.NotFoundException;
import java.time.Instant;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MediaController {

    public static final String NEXT_CURSOR_HEADER = "X-Next-Cursor";

    public record UrlResponse(String url, Instant expiresAt) {
    }

    private final MediaService service;
    private final PrincipalResolver principals;

    public MediaController(MediaService service, PrincipalResolver principals) {
        this.service = service;
        this.principals = principals;
    }

    /** Owner JWT 或 Publish_Token(media:read)。下一页游标放在响应头 X-Next-Cursor。 */
    @GetMapping("/api/media")
    ResponseEntity<List<MediaService.MediaRecord>> list(@RequestParam(required = false) String cursor,
                                                        @RequestParam(required = false) Integer limit) {
        MediaService.MediaPage page = service.list(cursor, limit);
        ResponseEntity.BodyBuilder b = ResponseEntity.ok().cacheControl(CacheControl.noStore());
        if (page.nextCursor() != null) {
            b.header(NEXT_CURSOR_HEADER, page.nextCursor());
        }
        return b.body(page.items());
    }

    /** Visitor、媒体不存在、无权限三种情况返回完全相同的 404。响应不缓存。 */
    @GetMapping("/api/media/{mediaId}/url")
    ResponseEntity<UrlResponse> url(@PathVariable String mediaId) {
        ResolvedUrl url = service.urlFor(principals.current(), mediaId)
                .orElseThrow(() -> new NotFoundException("media url: not available"));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore().cachePrivate())
                .body(new UrlResponse(url.url(), url.expiresAt()));
    }
}
