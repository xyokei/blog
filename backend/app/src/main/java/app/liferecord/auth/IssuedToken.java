package app.liferecord.auth;

import java.time.Instant;

/** 签发的 JWT 及其过期时间。 */
public record IssuedToken(String token, Instant expiresAt) {
}
