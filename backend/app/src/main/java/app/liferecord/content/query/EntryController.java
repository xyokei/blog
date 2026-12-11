package app.liferecord.content.query;

import app.liferecord.auth.PrincipalResolver;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class EntryController {

    private final TimelineService timeline;
    private final EntryService entries;
    private final PrincipalResolver principals;

    public EntryController(TimelineService timeline, EntryService entries, PrincipalResolver principals) {
        this.timeline = timeline;
        this.entries = entries;
        this.principals = principals;
    }

    @GetMapping("/api/entries")
    ResponseEntity<PageResponse<EntrySummary>> list(@RequestParam(required = false) String lang,
                                                    @RequestParam(required = false) String type,
                                                    @RequestParam(required = false) String tag,
                                                    @RequestParam(required = false) String cursor,
                                                    @RequestParam(required = false) String limit) {
        return Responses.page(timeline.list(principals.current(), lang, type, tag, cursor, limit));
    }

    /** 详情含 Signed_URL 时带 Cache-Control: private, no-store。 */
    @GetMapping("/api/entries/{slug}")
    ResponseEntity<EntryDetail> detail(@PathVariable String slug, @RequestParam(required = false) String lang) {
        EntryDetail d = entries.detail(principals.current(), slug, lang);
        ResponseEntity.BodyBuilder b = ResponseEntity.ok().header("Vary", "Authorization");
        if (d.hasSignedUrl()) {
            b.cacheControl(CacheControl.noStore().cachePrivate());
        }
        return b.body(d);
    }
}
