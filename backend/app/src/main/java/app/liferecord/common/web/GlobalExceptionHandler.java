package app.liferecord.common.web;

import app.liferecord.common.HttpsRequiredException;
import app.liferecord.common.MediaImmutableConflictException;
import app.liferecord.common.NotFoundException;
import app.liferecord.common.RateLimitExceededException;
import app.liferecord.common.SlugConflictException;
import app.liferecord.common.ValidationException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * 所有错误统一为 RFC 7807。状态码映射见 design 11.1。
 * Spring MVC 自带异常(405、406、415、400 参数缺失、未定义端点 404 等)沿用基类的映射,
 * 只在 {@link #handleExceptionInternal} 中补充 requestId,并把 404 换成固定响应体。
 * 其他未列出的异常一律 500:日志记录完整堆栈,响应只含通用文案和 requestId。
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ValidationException.class)
    ResponseEntity<ProblemDetail> validation(ValidationException ex, HttpServletRequest req) {
        return ProblemFactory.validation(ex.errors(), req.getRequestURI());
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ProblemDetail> typeMismatch(MethodArgumentTypeMismatchException ex, HttpServletRequest req) {
        return ProblemFactory.of(HttpStatus.BAD_REQUEST, "invalid value for parameter '" + ex.getName() + "'",
                req.getRequestURI());
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ProblemDetail> unauthorized(AuthenticationException ex, HttpServletRequest req) {
        // 登录失败时"用户不存在"与"密码错误"必须得到相同的响应
        String detail = ex instanceof BadCredentialsException ? "invalid username or password"
                : "authentication required";
        return ProblemFactory.of(HttpStatus.UNAUTHORIZED, detail, req.getRequestURI());
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ProblemDetail> forbidden(AccessDeniedException ex, HttpServletRequest req) {
        return ProblemFactory.of(HttpStatus.FORBIDDEN, "access denied", req.getRequestURI());
    }

    @ExceptionHandler(HttpsRequiredException.class)
    ResponseEntity<ProblemDetail> httpsRequired(HttpsRequiredException ex, HttpServletRequest req) {
        return ProblemFactory.of(HttpStatus.FORBIDDEN, "this operation is disabled until HTTPS is declared",
                req.getRequestURI());
    }

    @ExceptionHandler(NotFoundException.class)
    ResponseEntity<ProblemDetail> notFound(NotFoundException ex) {
        LOG.info("not found: {}", ex.getMessage());
        return ProblemFactory.notFound();
    }

    @ExceptionHandler(MediaImmutableConflictException.class)
    ResponseEntity<ProblemDetail> conflict(MediaImmutableConflictException ex, HttpServletRequest req) {
        return ProblemFactory.of(HttpStatus.CONFLICT, ex.getMessage(), req.getRequestURI());
    }

    @ExceptionHandler(SlugConflictException.class)
    ResponseEntity<ProblemDetail> slugConflict(SlugConflictException ex, HttpServletRequest req) {
        return ProblemFactory.of(HttpStatus.CONFLICT, ex.getMessage(), req.getRequestURI());
    }

    @ExceptionHandler(RateLimitExceededException.class)
    ResponseEntity<ProblemDetail> tooManyRequests(RateLimitExceededException ex, HttpServletRequest req) {
        ResponseEntity<ProblemDetail> r = ProblemFactory.of(HttpStatus.TOO_MANY_REQUESTS, "too many requests",
                req.getRequestURI());
        return ResponseEntity.status(r.getStatusCode()).headers(r.getHeaders())
                .header(HttpHeaders.RETRY_AFTER, Long.toString(ex.retryAfterSeconds()))
                .body(r.getBody());
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> unexpected(Exception ex, HttpServletRequest req) {
        LOG.error("unhandled exception", ex);
        return ProblemFactory.of(HttpStatus.INTERNAL_SERVER_ERROR, "internal server error", null);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
                                                             HttpStatusCode statusCode, WebRequest request) {
        if (statusCode.value() == HttpStatus.NOT_FOUND.value()) {
            ResponseEntity<ProblemDetail> nf = ProblemFactory.notFound();
            return ResponseEntity.status(nf.getStatusCode()).headers(nf.getHeaders()).body(nf.getBody());
        }
        if (body instanceof ProblemDetail pd) {
            String requestId = org.slf4j.MDC.get(RequestContext.MDC_REQUEST_ID);
            if (requestId != null) {
                pd.setProperty("requestId", requestId);
            }
        }
        return super.handleExceptionInternal(ex, body, headers, statusCode, request);
    }
}
