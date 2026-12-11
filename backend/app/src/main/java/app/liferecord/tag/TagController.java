package app.liferecord.tag;

import app.liferecord.auth.PrincipalResolver;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 只读。不提供 Tag 的创建、重命名或删除端点。 */
@RestController
public class TagController {

    private final TagService service;
    private final PrincipalResolver principals;

    public TagController(TagService service, PrincipalResolver principals) {
        this.service = service;
        this.principals = principals;
    }

    @GetMapping("/api/tags")
    ResponseEntity<List<TagService.TagItem>> list(@RequestParam(required = false) String lang) {
        return ResponseEntity.ok().header("Vary", "Authorization").body(service.list(principals.current(), lang));
    }
}
