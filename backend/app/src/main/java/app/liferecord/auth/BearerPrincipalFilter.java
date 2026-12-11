package app.liferecord.auth;

import app.liferecord.common.web.ProblemFactory;
import app.liferecord.common.web.RequestContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 解析 Bearer 令牌并写入 SecurityContext。令牌缺失、过期或无效时不设置认证(匿名):
 * 读取端点按 Visitor 处理,需要认证的端点由 Security 返回 401。
 * 不是 Spring Bean,只在 SecurityFilterChain 中注册,避免被 Servlet 容器重复注册。
 */
final class BearerPrincipalFilter extends OncePerRequestFilter {

    private static final String AUTH_PATH_PREFIX = "/api/auth/";

    private final TokenAuthenticator tokens;

    BearerPrincipalFilter(TokenAuthenticator tokens) {
        this.tokens = tokens;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Optional<PrincipalAuthentication> auth = tokens.authenticate(request.getHeader("Authorization"));
        if (auth.isPresent()) {
            PrincipalAuthentication a = auth.get();
            // Publish_Token 不能调用登录相关端点(有效但权限不足 -> 403)
            if (a.principal() instanceof Principal.PublishClient
                    && request.getRequestURI().startsWith(AUTH_PATH_PREFIX)) {
                ProblemFactory.write(response, HttpStatus.FORBIDDEN, "access denied");
                return;
            }
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(a);
            SecurityContextHolder.setContext(context);
            MDC.put(RequestContext.MDC_PRINCIPAL, a.label());
        }
        try {
            chain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
