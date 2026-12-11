package app.liferecord.auth;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** 控制器取得当前请求主体的入口。没有有效令牌时是 Visitor。 */
@Component
public class PrincipalResolver {

    public Principal current() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a instanceof PrincipalAuthentication pa ? pa.principal() : new Principal.Visitor();
    }
}
