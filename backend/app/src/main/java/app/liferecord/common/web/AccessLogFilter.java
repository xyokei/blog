package app.liferecord.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 访问日志,每个请求一行。只记录 method、path、status、durationMs;
 * 不记录查询串(Signed_URL 的签名在查询串里),也不记录 Authorization、Cookie 和请求体。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
public class AccessLogFilter extends OncePerRequestFilter {

    private static final Logger ACCESS = LoggerFactory.getLogger("access");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long start = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            if (MDC.get(RequestContext.MDC_PRINCIPAL) == null) {
                MDC.put(RequestContext.MDC_PRINCIPAL, "visitor");
            }
            MDC.put("method", request.getMethod());
            MDC.put("path", request.getRequestURI());
            MDC.put("status", Integer.toString(response.getStatus()));
            MDC.put("durationMs", Long.toString((System.nanoTime() - start) / 1_000_000));
            try {
                ACCESS.info("request");
            } finally {
                MDC.remove("method");
                MDC.remove("path");
                MDC.remove("status");
                MDC.remove("durationMs");
                MDC.remove(RequestContext.MDC_PRINCIPAL);
            }
        }
    }
}
