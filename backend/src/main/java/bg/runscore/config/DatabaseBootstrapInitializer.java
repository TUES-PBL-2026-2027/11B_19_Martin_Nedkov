package bg.runscore.config;

import bg.runscore.repository.RaceRepository;
import bg.runscore.service.RaceDiscoveryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/**
 * Bootstraps an empty managed cloud PostgreSQL database (Render, Neon, Railway)
 * from db/init/*.sql when app.db.auto-init=true, applies idempotent post-init
 * migrations (06_+), reconciles canonical race series, and optionally kicks off
 * background Bulgarian race discovery.
 */
@Component
public class DatabaseBootstrapInitializer implements InitializingBean {

    private static final Logger log = LoggerFactory.getLogger(DatabaseBootstrapInitializer.class);

    private final DataSource dataSource;
    private final RaceDiscoveryService raceDiscoveryService;
    private final RaceRepository raceRepository;
    private final boolean autoInit;
    private final String initDir;
    private final boolean discoverOnStartup;

    public DatabaseBootstrapInitializer(
            DataSource dataSource,
            RaceDiscoveryService raceDiscoveryService,
            RaceRepository raceRepository,
            @Value("${app.db.auto-init:false}") boolean autoInit,
            @Value("${app.db.init-dir:/app/db/init}") String initDir,
            @Value("${app.sync.discover-on-startup:false}") boolean discoverOnStartup
    ) {
        this.dataSource = dataSource;
        this.raceDiscoveryService = raceDiscoveryService;
        this.raceRepository = raceRepository;
        this.autoInit = autoInit;
        this.initDir = initDir;
        this.discoverOnStartup = discoverOnStartup;
    }

    @Override
    public void afterPropertiesSet() throws Exception {
        if (autoInit) {
            initializeSchemaIfNeeded();
            try {
                raceRepository.reconcileRaceSeries();
            } catch (Exception ex) {
                log.warn("Race series reconciliation skipped: {}", ex.getMessage());
            }
        }
        if (discoverOnStartup) {
            triggerInitialDiscoveryIfNeeded();
        }
    }

    private void initializeSchemaIfNeeded() throws SQLException, IOException {
        Path sqlDir = resolveInitDir();
        if (sqlDir == null) {
            log.warn("DB_AUTO_INIT is enabled, but SQL init directory was not found (checked '{}', 'db/init', '../db/init').", initDir);
            return;
        }

        try (Connection conn = dataSource.getConnection()) {
            boolean hasRacesTable = regclassExists(conn, "public.races");
            boolean hasUsersTable = regclassExists(conn, "public.users");

            if (!hasRacesTable) {
                List<Path> scripts = listSqlScripts(sqlDir);
                log.info("Empty database detected. Executing {} init SQL scripts from {}...", scripts.size(), sqlDir);
                for (Path script : scripts) {
                    executeSqlFile(conn, script);
                }
                log.info("Database schema and seed initialization completed.");
            } else if (!hasUsersTable) {
                List<Path> incrementalScripts = listSqlScripts(sqlDir).stream()
                        .filter(p -> extractScriptNumber(p.getFileName().toString()) >= 3)
                        .toList();
                log.info("Missing users table detected. Applying {} incremental SQL scripts...", incrementalScripts.size());
                for (Path script : incrementalScripts) {
                    executeSqlFile(conn, script);
                }
                log.info("Incremental SQL migrations completed.");
            } else {
                log.info("Database schema already initialized (races & users tables present); applying idempotent maintenance scripts.");
                List<Path> postScripts = listSqlScripts(sqlDir).stream()
                        .filter(p -> extractScriptNumber(p.getFileName().toString()) >= 6)
                        .toList();
                for (Path script : postScripts) {
                    executeSqlFile(conn, script);
                }
            }
        }
    }

    private int extractScriptNumber(String fileName) {
        int underscore = fileName.indexOf('_');
        if (underscore <= 0) {
            return -1;
        }
        try {
            return Integer.parseInt(fileName.substring(0, underscore));
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    private void triggerInitialDiscoveryIfNeeded() {
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            long raceCount = 0L;
            try (ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM races")) {
                raceCount = rs.next() ? rs.getLong(1) : 0L;
            }
            long multiPlatformSources = 0L;
            try (ResultSet rs = stmt.executeQuery(
                    "SELECT COUNT(*) FROM sync_sources WHERE provider_key IN ('tracksport-live', 'trailseries-bg')"
            )) {
                multiPlatformSources = rs.next() ? rs.getLong(1) : 0L;
            }

            if (raceCount <= 8L || multiPlatformSources == 0L) {
                log.info("Scheduling async Bulgarian race discovery (races={}, multiPlatformSources={})...",
                        raceCount, multiPlatformSources);
                CompletableFuture.runAsync(() -> {
                    try {
                        Thread.sleep(3000L);
                        var summary = raceDiscoveryService.discoverAndSyncAll(12, true, "scheduled");
                        log.info("Initial background race discovery complete: {} races, {} finishers.",
                                summary.racesDiscovered(), summary.finishersImported());
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    } catch (Exception ex) {
                        log.warn("Initial background race discovery failed: {}", ex.getMessage());
                    }
                });
            }
        } catch (SQLException ex) {
            log.warn("Skipping initial discovery check: {}", ex.getMessage());
        }
    }

    private Path resolveInitDir() {
        List<Path> candidates = List.of(
                Path.of(initDir),
                Path.of("db/init"),
                Path.of("../db/init")
        );
        for (Path candidate : candidates) {
            if (Files.isDirectory(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private List<Path> listSqlScripts(Path dir) throws IOException {
        try (Stream<Path> files = Files.list(dir)) {
            return files
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".sql"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList();
        }
    }

    private boolean regclassExists(Connection conn, String regclass) throws SQLException {
        String sql = "SELECT to_regclass('" + regclass + "') IS NOT NULL";
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            return rs.next() && rs.getBoolean(1);
        }
    }

    private void executeSqlFile(Connection conn, Path script) throws IOException, SQLException {
        log.info("Applying SQL script: {}", script.getFileName());
        String sql = Files.readString(script, StandardCharsets.UTF_8);
        try (Statement stmt = conn.createStatement()) {
            stmt.execute(sql);
        }
    }
}
