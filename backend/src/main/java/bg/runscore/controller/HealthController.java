package bg.runscore.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/health")
public class HealthController {

    private final JdbcClient jdbcClient;

    public HealthController(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> health() {
        Map<String, Object> body = new LinkedHashMap<>();
        try {
            Long racesCount = jdbcClient.sql("SELECT COUNT(*) FROM races")
                    .query(Long.class)
                    .single();
            body.put("status", "ok");
            body.put("database", "up");
            body.put("racesCount", racesCount != null ? racesCount : 0L);
            body.put("timestamp", OffsetDateTime.now().toString());
            return ResponseEntity.ok(body);
        } catch (Exception ex) {
            body.put("status", "degraded");
            body.put("database", "down");
            body.put("timestamp", OffsetDateTime.now().toString());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(body);
        }
    }
}
