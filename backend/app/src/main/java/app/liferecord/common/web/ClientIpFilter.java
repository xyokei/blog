package app.liferecord.common.web;

import app.liferecord.common.config.SiteProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 仅当 TCP 对端属于可信 CIDR(Gateway 所在子网)时才采用 {@code X-Real-IP},否则使用 remoteAddr。
 * 登录限速、日志和审计都使用同一个结果,见 {@link RequestContext#clientIp}。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class ClientIpFilter extends OncePerRequestFilter {

    private final Cidr trusted;

    public ClientIpFilter(SiteProperties site) {
        this.trusted = Cidr.parse(site.trustedProxyCidr());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String ip = resolve(request.getRemoteAddr(), request.getHeader("X-Real-IP"));
        request.setAttribute(RequestContext.ATTR_CLIENT_IP, ip);
        MDC.put(RequestContext.MDC_CLIENT_IP, ip);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(RequestContext.MDC_CLIENT_IP);
        }
    }

    String resolve(String remoteAddr, String realIpHeader) {
        if (realIpHeader != null && trusted.contains(remoteAddr) && isIpLiteral(realIpHeader.trim())) {
            return realIpHeader.trim();
        }
        return remoteAddr;
    }

    /** 只接受 IP 字面量,避免把任意文本写进日志或限速键;不做 DNS 解析。 */
    private static boolean isIpLiteral(String s) {
        if (s.isEmpty() || !s.matches("[0-9A-Fa-f:.]+")) {
            return false;
        }
        try {
            InetAddress.getByName(s);
            return true;
        } catch (UnknownHostException e) {
            return false;
        }
    }
}
