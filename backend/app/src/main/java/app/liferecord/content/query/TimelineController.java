package app.liferecord.content.query;

import app.liferecord.auth.PrincipalResolver;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TimelineController {

    private final TimelineService service;
    private final PrincipalResolver principals;

    public TimelineController(TimelineService service, PrincipalResolver principals) {
        this.service = service;
        this.principals = principals;
    }

    @GetMapping("/api/timeline")
    ResponseEntity<PageResponse<EntrySummary>> timeline(@RequestParam(required = false) String lang,
                                                        @RequestParam(required = false) String from,
                                                        @RequestParam(required = false) String cursor,
                                                        @RequestParam(required = false) String limit) {
        return Responses.page(service.timeline(principals.current(), lang, from, cursor, limit));
    }
}
