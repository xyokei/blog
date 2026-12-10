package app.liferecord.common.web;

import app.liferecord.core.ValidationError;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.slf4j.MDC;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.json.JsonMapper;

/**
 * 构造 RFC 7807 响应。404 全部走 {@link #notFound()},内容固定,不回显 slug、语言码、媒体 ID 或查询参数,
 * 使"不存在"与"存在但不可见"不可区分。
 */
public final class ProblemFactory {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private ProblemFactory() {
    }

    public static ResponseEntity<ProblemDetail> notFound() {
        ProblemDetail pd = base(HttpStatus.NOT_FOUND, null);
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .cacheControl(CacheControl.noStore())
                .body(pd);
    }

    public static ResponseEntity<ProblemDetail> of(HttpStatus status, String detail, String instance) {
        ProblemDetail pd = base(status, detail);
        if (instance != null) {
            pd.setInstance(URI.create(instance));
        }
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(pd);
    }

    public static ResponseEntity<ProblemDetail> validation(List<ValidationError> errors, String instance) {
        String detail = errors.isEmpty() ? "validation failed"
                : errors.get(0).field() + ": " + errors.get(0).message();
        ProblemDetail pd = base(HttpStatus.BAD_REQUEST, detail);
        pd.setInstance(URI.create(instance));
        pd.setProperty("errors", errors.stream()
                .map(e -> java.util.Map.of("field", e.field(), "message", e.message())).toList());
        return ResponseEntity.badRequest().contentType(MediaType.APPLICATION_PROBLEM_JSON).body(pd);
    }

    private static ProblemDetail base(HttpStatus status, String detail) {
        ProblemDetail pd = ProblemDetail.forStatus(status);
        pd.setTitle(status.getReasonPhrase());
        if (detail != null) {
            pd.setDetail(detail);
        }
        String requestId = MDC.get(RequestContext.MDC_REQUEST_ID);
        if (requestId != null) {
            pd.setProperty("requestId", requestId);
        }
        return pd;
    }

    /** 供过滤器和 Spring Security 的入口点使用(此时还没有进入 MVC)。 */
    public static void write(HttpServletResponse response, HttpStatus status, String detail) throws IOException {
        ProblemDetail pd = base(status, status == HttpStatus.NOT_FOUND ? null : detail);
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        if (status == HttpStatus.NOT_FOUND) {
            response.setHeader("Cache-Control", "no-store");
        }
        response.getWriter().write(MAPPER.writeValueAsString(toMap(pd)));
    }

    private static java.util.Map<String, Object> toMap(ProblemDetail pd) {
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("type", String.valueOf(pd.getType()));
        m.put("title", pd.getTitle());
        m.put("status", pd.getStatus());
        if (pd.getDetail() != null) {
            m.put("detail", pd.getDetail());
        }
        if (pd.getInstance() != null) {
            m.put("instance", pd.getInstance().toString());
        }
        if (pd.getProperties() != null) {
            m.putAll(pd.getProperties());
        }
        return m;
    }
}
