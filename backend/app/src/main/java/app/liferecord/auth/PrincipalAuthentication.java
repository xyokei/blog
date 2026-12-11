package app.liferecord.auth;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/** 已通过令牌校验的认证结果。权限:ROLE_OWNER、ROLE_MEMBER、ROLE_PUBLISH、SCOPE_<范围>。 */
public final class PrincipalAuthentication extends AbstractAuthenticationToken {

    private final Principal principal;

    public PrincipalAuthentication(Principal principal) {
        super(authoritiesOf(principal));
        this.principal = principal;
        setAuthenticated(true);
    }

    private static Collection<GrantedAuthority> authoritiesOf(Principal p) {
        List<GrantedAuthority> out = new ArrayList<>();
        switch (p) {
            case Principal.Owner o -> out.add(new SimpleGrantedAuthority("ROLE_OWNER"));
            case Principal.Member m -> out.add(new SimpleGrantedAuthority("ROLE_MEMBER"));
            case Principal.PublishClient c -> {
                out.add(new SimpleGrantedAuthority("ROLE_PUBLISH"));
                c.scopes().forEach(s -> out.add(new SimpleGrantedAuthority("SCOPE_" + s)));
            }
            case Principal.Visitor v -> { }
        }
        return out;
    }

    @Override
    public Object getCredentials() {
        return "";
    }

    @Override
    public Object getPrincipal() {
        return principal;
    }

    public Principal principal() {
        return principal;
    }

    /** 日志用的主体标签,不含任何凭据信息。 */
    public String label() {
        return switch (principal) {
            case Principal.Owner o -> "owner";
            case Principal.Member m -> "member";
            case Principal.PublishClient c -> "publish-token";
            case Principal.Visitor v -> "visitor";
        };
    }
}
