package app.liferecord.content.write;

import app.liferecord.core.EntryPayload;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 内容写入端点。仅 Owner JWT 或 Publish_Token(content:write)可调用,权限规则在 SecurityConfig。
 * 不提供 Tag 创建、重命名、删除端点,也不提供批量导出端点。
 */
@RestController
public class EntryWriteController {

    private final EntryWriteService service;

    public EntryWriteController(EntryWriteService service) {
        this.service = service;
    }

    /**
     * 创建返回 201;整体替换或内容未变化返回 200。条目由请求体里的 id 定位,路径里的 slug 是它的网址标识。
     */
    @PutMapping("/api/entries/{slug}")
    ResponseEntity<Map<String, String>> put(@PathVariable String slug, @RequestBody EntryPayload body) {
        PutResult r = service.put(slug, body);
        return ResponseEntity.status(r.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(Map.of("slug", slug, "result", r.label()));
    }

    /**
     * 按固定 id 删除 Entry 及其关联,不删除媒体文件。成功 204,不存在 404。
     * 用固定 id 而不是 slug,因为 slug 可以修改,本地的 slug 不一定等于服务器上的。
     */
    @DeleteMapping("/api/entries/by-id/{id}")
    ResponseEntity<Void> delete(@PathVariable String id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
