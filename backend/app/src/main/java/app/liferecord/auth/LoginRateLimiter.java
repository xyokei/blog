package app.liferecord.auth;

import app.liferecord.common.RateLimitExceededException;
import app.liferecord.common.config.RateLimitProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * 按来源 IP 的滑动窗口限速(默认每分钟 10 次)。每次登录请求都计数,不论凭据是否正确。
 * 状态在进程内,重启后清零。
 */
@Component
public class LoginRateLimiter {

    private static final Duration WINDOW = Duration.ofMinutes(1);
    private static final int CLEANUP_THRESHOLD = 10_000;

    private final ConcurrentHashMap<String, Deque<Instant>> attempts = new ConcurrentHashMap<>();
    private final Clock clock;
    private final int limit;

    public LoginRateLimiter(RateLimitProperties props, Clock clock) {
        this.limit = props.loginPerMinute();
        this.clock = clock;
    }

    /** 允许则记一次并返回;超限则抛出 {@link RateLimitExceededException}。 */
    public void acquire(String clientIp) {
        Instant now = clock.instant();
        Instant cutoff = now.minus(WINDOW);
        if (attempts.size() > CLEANUP_THRESHOLD) {
            attempts.values().removeIf(d -> {
                synchronized (d) {
                    return d.isEmpty() || d.peekLast().isBefore(cutoff);
                }
            });
        }
        Deque<Instant> deque = attempts.computeIfAbsent(clientIp, k -> new ArrayDeque<>());
        synchronized (deque) {
            while (!deque.isEmpty() && !deque.peekFirst().isAfter(cutoff)) {
                deque.pollFirst();
            }
            if (deque.size() >= limit) {
                long wait = Duration.between(now, deque.peekFirst().plus(WINDOW)).toSeconds() + 1;
                throw new RateLimitExceededException(Math.max(1, wait));
            }
            deque.addLast(now);
        }
    }
}
