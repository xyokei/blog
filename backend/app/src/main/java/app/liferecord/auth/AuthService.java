package app.liferecord.auth;

import app.liferecord.common.HttpsRequiredException;
import app.liferecord.common.config.SiteProperties;
import java.util.Optional;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * 登录流程,顺序固定:先判 HTTPS 开关,再判限速,最后校验凭据。
 * 用户不存在时也对假哈希做一次校验,使两种失败的耗时和响应一致。
 */
@Service
public class AuthService {

    private static final int MAX_PASSWORD_LENGTH = 1024;

    private final SiteProperties site;
    private final LoginRateLimiter limiter;
    private final UserAccounts users;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final String dummyHash;

    public AuthService(SiteProperties site, LoginRateLimiter limiter, UserAccounts users, PasswordEncoder encoder,
                       JwtService jwt) {
        this.site = site;
        this.limiter = limiter;
        this.users = users;
        this.encoder = encoder;
        this.jwt = jwt;
        this.dummyHash = encoder.encode("dummy-password-used-for-timing-only");
    }

    public IssuedToken login(String username, String password, String clientIp) {
        if (!site.https()) {
            throw new HttpsRequiredException();
        }
        limiter.acquire(clientIp);

        Optional<UserEntity> user = username == null || username.isBlank()
                ? Optional.empty() : users.findByUsername(username);
        String hash = user.map(u -> u.passwordHash).orElse(dummyHash);
        boolean passwordOk = password != null && password.length() <= MAX_PASSWORD_LENGTH
                && encoder.matches(password, hash);
        if (user.isEmpty() || !passwordOk || !isKnownRole(user.get().role)) {
            throw new BadCredentialsException("invalid credentials");
        }
        return jwt.issue(user.get().username, user.get().role);
    }

    private static boolean isKnownRole(String role) {
        return "owner".equals(role) || "member".equals(role);
    }
}
