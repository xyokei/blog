package app.liferecord.health;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.Properties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /health}:只检查数据库能否连通。使用独立的短超时连接(2 秒),不占用业务连接池。
 * 响应体只有 status 一个字段,不含版本、连接串或资源信息;不检查对象存储。
 */
@RestController
public class HealthController {

    private static final Logger LOG = LoggerFactory.getLogger(HealthController.class);
    private static final int TIMEOUT_MS = 2000;

    private final String url;
    private final String username;
    private final String password;

    public HealthController(@Value("${spring.datasource.url}") String url,
                            @Value("${spring.datasource.username}") String username,
                            @Value("${spring.datasource.password}") String password) {
        this.url = url;
        this.username = username;
        this.password = password;
    }

    @GetMapping("/health")
    ResponseEntity<Map<String, String>> health() {
        boolean up = databaseReachable();
        return ResponseEntity.status(up ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("status", up ? "UP" : "DOWN"));
    }

    private boolean databaseReachable() {
        Properties props = new Properties();
        props.setProperty("user", username);
        props.setProperty("password", password);
        props.setProperty("connectTimeout", Integer.toString(TIMEOUT_MS));
        props.setProperty("socketTimeout", Integer.toString(TIMEOUT_MS));
        try (Connection c = DriverManager.getConnection(url, props); Statement s = c.createStatement()) {
            s.setQueryTimeout(2);
            return s.execute("SELECT 1");
        } catch (SQLException e) {
            // 只记录异常类型,不记录消息(消息里可能含连接串)
            LOG.warn("health check failed: {}", e.getClass().getSimpleName());
            return false;
        }
    }
}
