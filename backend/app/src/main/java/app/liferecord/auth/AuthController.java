package app.liferecord.auth;

import app.liferecord.common.web.RequestContext;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AuthController {

    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    /** 不记录请求体。响应带 Cache-Control: no-store。 */
    @PostMapping("/api/auth/login")
    ResponseEntity<LoginResponse> login(@RequestBody LoginRequest body, HttpServletRequest request) {
        IssuedToken t = auth.login(body.username(), body.password(), RequestContext.clientIp(request));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new LoginResponse(t.token(), t.expiresAt()));
    }
}
