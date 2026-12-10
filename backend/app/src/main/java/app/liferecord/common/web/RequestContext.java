package app.liferecord.common.web;

import jakarta.servlet.http.HttpServletRequest;

/** 过滤器写入、其他代码读取的请求级信息。 */
public final class RequestContext {

    public static final String MDC_REQUEST_ID = "requestId";
    public static final String MDC_CLIENT_IP = "clientIp";
    public static final String MDC_PRINCIPAL = "principal";
    static final String ATTR_CLIENT_IP = RequestContext.class.getName() + ".clientIp";

    private RequestContext() {
    }

    /** 由 {@link ClientIpFilter} 解析出的客户端 IP;过滤器未运行时退回 remoteAddr。 */
    public static String clientIp(HttpServletRequest request) {
        Object v = request.getAttribute(ATTR_CLIENT_IP);
        return v instanceof String s ? s : request.getRemoteAddr();
    }
}
