package app.liferecord.auth;

import app.liferecord.common.config.JwtProperties;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.nimbusds.jose.proc.SecurityContext;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;

/**
 * HS256 JWT 的签发与解析。有效期检查使用注入的 {@link Clock}(解码器自带的时间戳校验被关闭),
 * 过期、签名错误和格式错误都按"无效"处理,由调用方决定是 Visitor 还是 401。
 */
@Component
public class JwtService {

    static final String ROLE_CLAIM = "role";

    private final NimbusJwtEncoder encoder;
    private final NimbusJwtDecoder decoder;
    private final Clock clock;
    private final JwtProperties props;

    public JwtService(JwtProperties props, Clock clock) {
        SecretKey key = new SecretKeySpec(props.secret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<SecurityContext>(key));
        this.decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        this.decoder.setJwtValidator(jwt -> OAuth2TokenValidatorResult.success());
        this.clock = clock;
        this.props = props;
    }

    public IssuedToken issue(String username, String role) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        Instant exp = now.plus(props.ttl());
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(username)
                .issuedAt(now)
                .expiresAt(exp)
                .claim(ROLE_CLAIM, role)
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new IssuedToken(token, exp);
    }

    /** 有效的 owner/member JWT 返回对应主体;其他情况返回空。 */
    public Optional<Principal> parse(String token) {
        try {
            Jwt jwt = decoder.decode(token);
            Instant exp = jwt.getExpiresAt();
            if (exp == null || !clock.instant().isBefore(exp) || jwt.getSubject() == null) {
                return Optional.empty();
            }
            return switch (String.valueOf(jwt.getClaimAsString(ROLE_CLAIM))) {
                case "owner" -> Optional.of(new Principal.Owner(jwt.getSubject()));
                case "member" -> Optional.of(new Principal.Member(jwt.getSubject()));
                default -> Optional.empty();
            };
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }
}
