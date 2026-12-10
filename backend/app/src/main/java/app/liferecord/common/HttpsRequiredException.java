package app.liferecord.common;

/** {@code site.https} 未声明为 true 时拒绝登录等敏感操作,映射为 403。 */
public class HttpsRequiredException extends RuntimeException {
    public HttpsRequiredException() {
        super("HTTPS is not declared for this site");
    }
}
