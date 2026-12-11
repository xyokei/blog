package app.liferecord.auth;

import java.util.Optional;
import org.springframework.stereotype.Component;

/** 解析 {@code Authorization: Bearer <令牌>}:{@code lrs_} 前缀走 Publish_Token,否则按 JWT。 */
@Component
public class TokenAuthenticator {

    private static final String BEARER = "bearer ";

    private final JwtService jwt;
    private final PublishTokenVerifier publishTokens;

    public TokenAuthenticator(JwtService jwt, PublishTokenVerifier publishTokens) {
        this.jwt = jwt;
        this.publishTokens = publishTokens;
    }

    /** 头缺失、格式不对、令牌过期或无效时返回空。 */
    public Optional<PrincipalAuthentication> authenticate(String authorizationHeader) {
        if (authorizationHeader == null || authorizationHeader.length() <= BEARER.length()
                || !authorizationHeader.regionMatches(true, 0, BEARER, 0, BEARER.length())) {
            return Optional.empty();
        }
        String token = authorizationHeader.substring(BEARER.length()).trim();
        Optional<? extends Principal> p = token.startsWith(PublishTokenVerifier.PREFIX)
                ? publishTokens.verify(token)
                : jwt.parse(token);
        return p.map(PrincipalAuthentication::new);
    }
}
