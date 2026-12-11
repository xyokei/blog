package app.liferecord.auth;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Web 与 User_CLI 共用的认证相关 Bean。 */
@Configuration(proxyBeanMethods = false)
public class AuthBeans {

    /**
     * Argon2id:内存 19 MiB、2 次迭代、并行度 1(OWASP 推荐的最低档),
     * 在 4 GB 服务器上单次约 100 ms。如实测偏离可调整 memory/iterations。
     */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new Argon2PasswordEncoder(16, 32, 1, 19456, 2);
    }

    /**
     * 声明一个永远拒绝的 AuthenticationManager,使 Spring Boot 不再自动创建带随机密码的内存用户
     * (其密码会被打印到日志)。登录由 AuthService 自己校验,不走 AuthenticationManager。
     */
    @Bean
    AuthenticationManager authenticationManager() {
        return authentication -> {
            throw new BadCredentialsException("not supported");
        };
    }
}
