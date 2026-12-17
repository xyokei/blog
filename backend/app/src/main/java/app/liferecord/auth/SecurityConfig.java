package app.liferecord.auth;

import app.liferecord.common.web.ProblemFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;

/**
 * 最小过滤器链:无会话、无表单登录、无注册端点。只对需要令牌的端点设置规则,
 * 其余请求放行到 MVC,因此未定义的端点返回 404 而不是 401/403。
 * 令牌缺失或无效 -> 401;令牌有效但权限不足 -> 403。
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@Profile("!usercli")
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, TokenAuthenticator tokens) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((request, response, ex) -> {
                            response.setHeader("WWW-Authenticate", "Bearer");
                            ProblemFactory.write(response, HttpStatus.UNAUTHORIZED, "authentication required");
                        })
                        .accessDeniedHandler((request, response, ex) ->
                                ProblemFactory.write(response, HttpStatus.FORBIDDEN, "access denied")))
                .addFilterBefore(new BearerPrincipalFilter(tokens), AnonymousAuthenticationFilter.class)
                .authorizeHttpRequests(a -> a
                        .requestMatchers(HttpMethod.PUT, "/api/entries/*")
                        .hasAnyAuthority("ROLE_OWNER", "SCOPE_content:write")
                        .requestMatchers(HttpMethod.DELETE, "/api/entries/by-id/*")
                        .hasAnyAuthority("ROLE_OWNER", "SCOPE_content:write")
                        .requestMatchers(HttpMethod.GET, "/api/media")
                        .hasAnyAuthority("ROLE_OWNER", "SCOPE_media:read")
                        .anyRequest().permitAll());
        return http.build();
    }
}
