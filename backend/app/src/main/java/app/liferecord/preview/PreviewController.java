package app.liferecord.preview;

import java.util.Optional;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /preview/{lang}/{slug}},只给 Gateway 内部使用(不对外路由)。
 * 不存在、draft、members、非法 slug 返回同一个状态码、同一个响应体和同一组响应头。
 */
@RestController
public class PreviewController {

    private final IndexHtmlProvider indexHtml;
    private final PreviewService service;

    public PreviewController(IndexHtmlProvider indexHtml, PreviewService service) {
        this.indexHtml = indexHtml;
        this.service = service;
    }

    @GetMapping("/preview/{lang}/{slug}")
    ResponseEntity<String> preview(@PathVariable String lang, @PathVariable String slug) {
        Optional<String> html = indexHtml.get();
        if (html.isEmpty()) {
            // 从未成功读取过 index.html:由 Gateway 的 error_page 回退到 SPA
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).build();
        }
        Optional<String> rendered = service.render(html.get(), lang, slug);
        HttpStatus status = rendered.isPresent() ? HttpStatus.OK : HttpStatus.NOT_FOUND;
        return ResponseEntity.status(status)
                .contentType(new MediaType("text", "html", java.nio.charset.StandardCharsets.UTF_8))
                .cacheControl(CacheControl.noCache())
                .body(rendered.orElseGet(() -> service.generic(html.get())));
    }
}
