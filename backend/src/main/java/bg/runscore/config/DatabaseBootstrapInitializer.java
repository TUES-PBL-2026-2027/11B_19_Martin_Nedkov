package bg.runscore.config;

import bg.runscore.repository.RaceRepository;
import bg.runscore.service.RaceDiscoveryService;
import bg.runscore.service.SyncOrchestratorService;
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
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/**
 * Bootstraps an empty managed cloud PostgreSQL database (Render, Neon, Railway)
 * from db/init/*.sql when app.db.auto-init=true, tracks applied migrations in
 * schema_migrations so restarts stay fast, and runs series reconciliation &
 * race discovery asynchronously so HTTP port binding is never delayed.
 */
@Component
public class DatabaseBootstrapInitializer implements InitializingBean {

    private static final Logger log = LoggerFactory.getLogger(DatabaseBootstrapInitializer.class);

    private final DataSource dataSource;
    private final RaceDiscoveryService raceDiscoveryService;
    private final RaceRepository raceRepository;
    private final SyncOrchestratorService syncOrchestratorService;
    private final boolean autoInit;
    private final String initDir;
    private final boolean discoverOnStartup;

    public DatabaseBootstrapInitializer(
            DataSource dataSource,
            RaceDiscoveryService raceDiscoveryService,
            RaceRepository raceRepository,
            SyncOrchestratorService syncOrchestratorService,
            @Value("${app.db.auto-init:false}") boolean autoInit,
            @Value("${app.db.init-dir:/app/db/init}") String initDir,
            @Value("${app.sync.discover-on-startup:false}") boolean discoverOnStartup
    ) {
        this.dataSource = dataSource;
        this.raceDiscoveryService = raceDiscoveryService;
        this.raceRepository = raceRepository;
        this.syncOrchestratorService = syncOrchestratorService;
        this.autoInit = autoInit;
        this.initDir = initDir;
        this.discoverOnStartup = discoverOnStartup;
    }

    @Override
    public void afterPropertiesSet() throws Exception {
        if (autoInit) {
            initializeSchemaIfNeeded();
            scheduleSeriesReconciliationIfNeeded();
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

            ensureMigrationsTable(conn);
            Set<String> applied = loadAppliedMigrations(conn);

            if (!hasRacesTable) {
                List<Path> scripts = listSqlScripts(sqlDir);
                log.info("Empty database detected. Executing {} init SQL scripts from {}...", scripts.size(), sqlDir);
                for (Path script : scripts) {
                    executeSqlFile(conn, script);
                    markMigrationApplied(conn, script.getFileName().toString());
                }
                log.info("Database schema and seed initialization completed.");
            } else if (!hasUsersTable) {
                List<Path> incrementalScripts = listSqlScripts(sqlDir).stream()
                        .filter(p -> extractScriptNumber(p.getFileName().toString()) >= 3)
                        .filter(p -> !applied.contains(p.getFileName().toString()))
                        .toList();
                for (Path script : incrementalScripts) {
                    executeSqlFile(conn, script);
                    markMigrationApplied(conn, script.getFileName().toString());
                }
            } else {
                List<Path> pendingPostScripts = listSqlScripts(sqlDir).stream()
                        .filter(p -> extractScriptNumber(p.getFileName().toString()) >= 6)
                        .filter(p -> !applied.contains(p.getFileName().toString()))
                        .toList();
                if (pendingPostScripts.isEmpty()) {
                    log.info("Database schema up-to-date (all post-init migrations already applied).");
                } else {
                    log.info("Applying {} pending post-init SQL migrations...", pendingPostScripts.size());
                    for (Path script : pendingPostScripts) {
                        executeSqlFile(conn, script);
                        markMigrationApplied(conn, script.getFileName().toString());
                    }
                }
            }
        }
    }

    private void ensureMigrationsTable(Connection conn) throws SQLException {
        try (Statement stmt = conn.createStatement()) {
            stmt.execute("""
                    CREATE TABLE IF NOT EXISTS schema_migrations (
                        filename   TEXT PRIMARY KEY,
                        applied_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
        }
    }

    private Set<String> loadAppliedMigrations(Connection conn) throws SQLException {
        Set<String> names = new HashSet<>();
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT filename FROM schema_migrations")) {
            while (rs.next()) {
                names.add(rs.getString(1));
            }
        }
        return names;
    }

    private void markMigrationApplied(Connection conn, String filename) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO schema_migrations (filename) VALUES (?) ON CONFLICT (filename) DO NOTHING"
        )) {
            ps.setString(1, filename);
            ps.executeUpdate();
        }
    }

    private void scheduleSeriesReconciliationIfNeeded() {
        CompletableFuture.runAsync(() -> {
            try (Connection conn = dataSource.getConnection();
                 Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM races WHERE series_id IS NULL")) {
                long unlinked = rs.next() ? rs.getLong(1) : 0L;
                if (unlinked > 0L) {
                    log.info("Reconciling {} unlinked races into race_series asynchronously...", unlinked);
                    raceRepository.reconcileRaceSeries();
                }
            } catch (Exception ex) {
                log.warn("Async race series reconciliation skipped: {}", ex.getMessage());
            }
        });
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
            long raceCount = queryCount(stmt, "SELECT COUNT(*) FROM races");
            long fiveKmCount = queryCount(stmt, "SELECT COUNT(*) FROM races WHERE slug LIKE '5kmrun-%'");
            long flagshipSofiaCount = queryCount(
                    stmt, "SELECT COUNT(*) FROM races WHERE slug LIKE 'bgmajor-%'"
            );
            long raceTrackingCount = queryCount(
                    stmt, "SELECT COUNT(*) FROM races WHERE slug LIKE 'rt-%'"
            );
            long sporthiveCount = queryCount(
                    stmt, "SELECT COUNT(*) FROM races WHERE slug LIKE 'sh-%'"
            );
            long timedUltraCount = queryCount(
                    stmt, "SELECT COUNT(*) FROM race_distances WHERE ranking_mode = 'distance'"
            );
            long emptyCompletedRtbg = queryCount(stmt, """
                    SELECT COUNT(*) FROM (
                        SELECT r.id
                        FROM races r
                        LEFT JOIN race_distances rd ON rd.race_id = r.id
                        LEFT JOIN results res ON res.race_distance_id = rd.id
                        WHERE r.slug LIKE 'rtbg%' AND r.status = 'completed'
                        GROUP BY r.id
                        HAVING COUNT(res.id) = 0
                    ) t
                    """);
            long emptyCompletedTs = queryCount(stmt, """
                    SELECT COUNT(*) FROM (
                        SELECT r.id
                        FROM races r
                        JOIN race_distances rd ON rd.race_id = r.id
                        JOIN sync_sources ss ON ss.race_distance_id = rd.id
                        LEFT JOIN results res ON res.race_distance_id = rd.id
                        WHERE r.slug LIKE 'ts%' AND r.status = 'completed'
                        GROUP BY r.id
                        HAVING COUNT(res.id) = 0
                    ) t
                    """);

            long emptyCompletedSynced = queryCount(stmt, """
                    SELECT COUNT(*) FROM (
                        SELECT rd.id
                        FROM races r
                        JOIN race_distances rd ON rd.race_id = r.id
                        JOIN sync_sources ss ON ss.race_distance_id = rd.id
                        LEFT JOIN results res ON res.race_distance_id = rd.id
                        WHERE r.status = 'completed'
                        GROUP BY rd.id
                        HAVING COUNT(res.id) = 0
                    ) t
                    """);
            long emptyCompletedTrailseries = queryCount(stmt, """
                    SELECT COUNT(*) FROM (
                        SELECT r.id
                        FROM races r
                        LEFT JOIN race_distances rd ON rd.race_id = r.id
                        LEFT JOIN results res ON res.race_distance_id = rd.id
                        WHERE r.slug LIKE 'trailseries%' AND r.status = 'completed'
                        GROUP BY r.id
                        HAVING COUNT(res.id) = 0
                    ) t
                    """);

            long hasNationalityColumn = queryCount(stmt, """
                    SELECT COUNT(*)
                    FROM information_schema.columns
                    WHERE table_schema = 'public'
                      AND table_name = 'runners'
                      AND column_name = 'nationality'
                    """);
            long untaggedMajorRunners = hasNationalityColumn > 0L
                    ? queryCount(stmt, """
                            SELECT COUNT(DISTINCT run.id)
                            FROM runners run
                            JOIN results res ON res.runner_id = run.id
                            JOIN race_distances rd ON rd.id = res.race_distance_id
                            JOIN races r ON r.id = rd.race_id
                            WHERE (run.nationality IS NULL OR run.nationality = '')
                              AND (r.slug LIKE 'bgmajor%' OR r.slug LIKE 'sh%')
                            """)
                    : 0L;
            boolean needsNationalityBackfill = untaggedMajorRunners > 0L;

            if (raceCount <= 8L || flagshipSofiaCount == 0L || fiveKmCount < 180L
                    || raceTrackingCount == 0L || sporthiveCount == 0L
                    || timedUltraCount == 0L || emptyCompletedRtbg > 0L || emptyCompletedTs > 0L
                    || emptyCompletedTrailseries > 0L) {
                log.info("Scheduling async Bulgarian race discovery (races={}, 5kmrun={}, flagship={}, raceTracking={}, sporthive={}, timedUltra={}, emptyRtbg={}, emptyTs={}, emptyTrailseries={}, untaggedMajor={})...",
                        raceCount, fiveKmCount, flagshipSofiaCount, raceTrackingCount, sporthiveCount, timedUltraCount, emptyCompletedRtbg, emptyCompletedTs, emptyCompletedTrailseries, untaggedMajorRunners);
                CompletableFuture.runAsync(() -> {
                    try {
                        Thread.sleep(4000L);
                        if (needsNationalityBackfill) {
                            int natProcessed = syncOrchestratorService.backfillRunnerNationalities();
                            log.info("Background runner nationality backfill complete: {} records processed.", natProcessed);
                        }
                        if (emptyCompletedSynced > 0L) {
                            int resynced = syncOrchestratorService.resyncEmptyCompletedSources();
                            log.info("Background auto-resync of empty completed sources complete: {} finishers imported.", resynced);
                        }
                        if (emptyCompletedTrailseries > 0L) {
                            var archiveSummary = raceDiscoveryService.backfillArchive(4, 30, true, "scheduled");
                            log.info("Background archive rediscovery complete: {} races, {} finishers.",
                                    archiveSummary.racesDiscovered(), archiveSummary.finishersImported());
                        } else {
                            var summary = raceDiscoveryService.discoverAndSyncAll(40, true, "scheduled");
                            log.info("Background race discovery complete: {} races, {} finishers.",
                                    summary.racesDiscovered(), summary.finishersImported());
                        }
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    } catch (Exception ex) {
                        log.warn("Background race discovery failed: {}", ex.getMessage());
                    }
                });
            } else if (emptyCompletedSynced > 0L || needsNationalityBackfill) {
                log.info("Scheduling async auto-resync/nationality backfill (emptyCompleted={}, untaggedMajorRunners={})...",
                        emptyCompletedSynced, untaggedMajorRunners);
                CompletableFuture.runAsync(() -> {
                    try {
                        Thread.sleep(4000L);
                        if (needsNationalityBackfill) {
                            int natProcessed = syncOrchestratorService.backfillRunnerNationalities();
                            log.info("Background runner nationality backfill complete: {} records processed.", natProcessed);
                        }
                        if (emptyCompletedSynced > 0L) {
                            int resynced = syncOrchestratorService.resyncEmptyCompletedSources();
                            log.info("Background auto-resync of empty completed sources complete: {} finishers imported.", resynced);
                        }
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    } catch (Exception ex) {
                        log.warn("Background auto-resync failed: {}", ex.getMessage());
                    }
                });
            }
        } catch (SQLException ex) {
            log.warn("Skipping initial discovery check: {}", ex.getMessage());
        }
    }

    private long queryCount(Statement stmt, String sql) throws SQLException {
        try (ResultSet rs = stmt.executeQuery(sql)) {
            return rs.next() ? rs.getLong(1) : 0L;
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
        String fileName = script.getFileName().toString();
        String sql = Files.readString(script, StandardCharsets.UTF_8);

        int maxAttempts = 6;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            log.info("Applying SQL script: {} (attempt {}/{})", fileName, attempt, maxAttempts);
            try (Statement stmt = conn.createStatement()) {
                stmt.execute(sql);
                return;
            } catch (SQLException ex) {
                String sqlState = ex.getSQLState();
                boolean retryableLockError = "40P01".equals(sqlState)
                        || "40001".equals(sqlState)
                        || "55P03".equals(sqlState);
                if (!retryableLockError || attempt == maxAttempts) {
                    throw ex;
                }
                long sleepMs = attempt * 3000L;
                log.warn("Transient DB lock/deadlock ({}) applying {}; retrying in {} ms...",
                        sqlState, fileName, sleepMs);
                try {
                    Thread.sleep(sleepMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw ex;
                }
            }
        }
    }
}
