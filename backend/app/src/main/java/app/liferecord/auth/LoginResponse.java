package app.liferecord.auth;

import java.time.Instant;

public record LoginResponse(String token, Instant expiresAt) {
}
