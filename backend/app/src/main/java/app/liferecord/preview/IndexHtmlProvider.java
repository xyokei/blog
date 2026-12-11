package app.liferecord.preview;

import app.liferecord.common.config.SiteProperties;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 通过内部网络读取前端容器的 index.html。成功结果缓存 60 秒;读取失败时继续使用最后一次成功的副本;
 * 从未成功过则返回空(预览返回 502,由 Gateway 回退到 SPA)。失败后 10 秒内不再重试,避免每个请求都等超时。
 */
@Component
public class IndexHtmlProvider {

    private static final Logger LOG = LoggerFactory.getLogger(IndexHtmlProvider.class);
    private static final Duration TTL = Duration.ofSeconds(60);
    private static final Duration RETRY_BACKOFF = Duration.ofSeconds(10);

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final URI url;
    private final Clock clock;

    private String lastGood;
    private Instant fetchedAt = Instant.MIN;
    private Instant lastFailureAt = Instant.MIN;

    public IndexHtmlProvider(SiteProperties site, Clock clock) {
        this.url = URI.create(site.indexHtmlUrl());
        this.clock = clock;
    }

    public synchronized Optional<String> get() {
        Instant now = clock.instant();
        if (lastGood != null && now.isBefore(fetchedAt.plus(TTL))) {
            return Optional.of(lastGood);
        }
        if (now.isBefore(lastFailureAt.plus(RETRY_BACKOFF))) {
            return Optional.ofNullable(lastGood);
        }
        try {
            HttpResponse<String> response = http.send(
                    HttpRequest.newBuilder(url).timeout(Duration.ofSeconds(3)).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                lastGood = response.body();
                fetchedAt = now;
                return Optional.of(lastGood);
            }
            LOG.warn("index.html fetch returned status {}", response.statusCode());
        } catch (IOException e) {
            LOG.warn("index.html fetch failed: {}", e.getClass().getSimpleName());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        lastFailureAt = now;
        return Optional.ofNullable(lastGood);
    }
}
