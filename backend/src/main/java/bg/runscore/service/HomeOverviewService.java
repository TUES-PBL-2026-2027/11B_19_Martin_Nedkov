package bg.runscore.service;

import bg.runscore.domain.model.RaceSurface;
import bg.runscore.dto.HomeOverviewDto;
import bg.runscore.dto.HomeRecentRaceDto;
import bg.runscore.dto.HomeRecordHighlightDto;
import bg.runscore.dto.RaceSummaryDto;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class HomeOverviewService {

    private static final long CACHE_TTL_MS = 120_000L;
    private static final int MAX_RECENT_RESULTS = 8;
    private static final int MAX_WEEKLY_5KMRUN_CARDS = 1;

    private record CachedHome(HomeOverviewDto dto, long cachedAtMs) {
        boolean isExpired() {
            return System.currentTimeMillis() - cachedAtMs > CACHE_TTL_MS;
        }
    }

    private record PlatformTotals(long totalRaces, long totalRunners, long totalResults) {
    }

    private record RecentRaceRow(
            UUID id,
            String slug,
            String name,
            String city,
            OffsetDateTime startDate,
            String surface,
            int finishersCount
    ) {
    }

    private record FlagshipDistance(UUID id, String label, String rankingMode) {
    }

    private record WinnerMark(String gender, String runnerName, String runnerSlug, String displayMark) {
    }

    private final JdbcClient jdbcClient;
    private final RaceService raceService;
    private final RankingsService rankingsService;
    private volatile CachedHome cachedHome;

    public HomeOverviewService(
            JdbcClient jdbcClient,
            RaceService raceService,
            RankingsService rankingsService
    ) {
        this.jdbcClient = jdbcClient;
        this.raceService = raceService;
        this.rankingsService = rankingsService;
    }

    public HomeOverviewDto getOverview() {
        CachedHome snapshot = this.cachedHome;
        if (snapshot != null && !snapshot.isExpired()) {
            return snapshot.dto();
        }

        PlatformTotals totals = jdbcClient.sql("""
                        SELECT
                          (SELECT COUNT(*) FROM races) AS total_races,
                          (SELECT COUNT(*) FROM runners WHERE is_hidden = FALSE) AS total_runners,
                          (SELECT COUNT(*) FROM results WHERE status = 'finished'
                              OR (distance_achieved_km IS NOT NULL AND distance_achieved_km > 0)) AS total_results
                        """)
                .query((rs, rowNum) -> new PlatformTotals(
                        rs.getLong("total_races"),
                        rs.getLong("total_runners"),
                        rs.getLong("total_results")
                ))
                .single();

        List<RaceSummaryDto> liveRaces = raceService.listRaces("live", null, null);
        List<RaceSummaryDto> upcomingRaces = raceService.listRaces("upcoming", null, null)
                .stream()
                .limit(4)
                .toList();

        List<HomeRecentRaceDto> recentResults = loadRecentResultsWithWinners();
        List<HomeRecordHighlightDto> recordHighlights = rankingsService.getRecordHighlights();

        HomeOverviewDto dto = new HomeOverviewDto(
                totals.totalRaces(),
                totals.totalRunners(),
                totals.totalResults(),
                liveRaces,
                recentResults,
                upcomingRaces,
                recordHighlights
        );
        this.cachedHome = new CachedHome(dto, System.currentTimeMillis());
        return dto;
    }

    private List<HomeRecentRaceDto> loadRecentResultsWithWinners() {
        List<RecentRaceRow> candidates = jdbcClient.sql("""
                        SELECT r.id, r.slug, r.name, r.city, r.start_date, r.surface,
                               COUNT(res.id) FILTER (
                                   WHERE res.status = 'finished'
                                      OR (rd.ranking_mode = 'distance' AND res.distance_achieved_km IS NOT NULL AND res.distance_achieved_km > 0)
                               )::INTEGER AS finishers_count
                        FROM races r
                        JOIN race_distances rd ON rd.race_id = r.id
                        JOIN results res ON res.race_distance_id = rd.id
                        WHERE r.status = 'completed'
                        GROUP BY r.id
                        HAVING COUNT(res.id) FILTER (
                            WHERE res.status = 'finished'
                               OR (rd.ranking_mode = 'distance' AND res.distance_achieved_km IS NOT NULL AND res.distance_achieved_km > 0)
                        ) > 0
                        ORDER BY r.start_date DESC
                        LIMIT 35
                        """)
                .query((rs, rowNum) -> new RecentRaceRow(
                        rs.getObject("id", UUID.class),
                        rs.getString("slug"),
                        rs.getString("name"),
                        rs.getString("city"),
                        rs.getObject("start_date", OffsetDateTime.class),
                        rs.getString("surface"),
                        rs.getInt("finishers_count")
                ))
                .list();

        List<RecentRaceRow> diverseSelection = new ArrayList<>(MAX_RECENT_RESULTS);
        int fiveKmRunCount = 0;
        for (RecentRaceRow candidate : candidates) {
            if (candidate.slug() != null && candidate.slug().startsWith("5kmrun")) {
                if (fiveKmRunCount >= MAX_WEEKLY_5KMRUN_CARDS) {
                    continue;
                }
                fiveKmRunCount++;
            }
            diverseSelection.add(candidate);
            if (diverseSelection.size() >= MAX_RECENT_RESULTS) {
                break;
            }
        }

        List<HomeRecentRaceDto> recent = new ArrayList<>(diverseSelection.size());
        for (RecentRaceRow row : diverseSelection) {
            FlagshipDistance flagship = findFlagshipDistance(row.id());
            WinnerMark menWinner = null;
            WinnerMark womenWinner = null;
            if (flagship != null) {
                List<WinnerMark> winners = findWinners(flagship.id(), flagship.rankingMode());
                for (WinnerMark w : winners) {
                    if ("M".equals(w.gender())) {
                        menWinner = w;
                    } else if ("F".equals(w.gender())) {
                        womenWinner = w;
                    }
                }
            }
            recent.add(new HomeRecentRaceDto(
                    row.slug(),
                    row.name(),
                    row.city(),
                    row.startDate(),
                    row.surface(),
                    toSurfaceBadge(row.surface()),
                    flagship != null ? flagship.label() : null,
                    row.finishersCount(),
                    menWinner != null ? menWinner.runnerName() : null,
                    menWinner != null ? menWinner.runnerSlug() : null,
                    menWinner != null ? menWinner.displayMark() : null,
                    womenWinner != null ? womenWinner.runnerName() : null,
                    womenWinner != null ? womenWinner.runnerSlug() : null,
                    womenWinner != null ? womenWinner.displayMark() : null
            ));
        }
        return recent;
    }

    private FlagshipDistance findFlagshipDistance(UUID raceId) {
        return jdbcClient.sql("""
                        SELECT rd.id, rd.label, COALESCE(rd.ranking_mode, 'time') AS ranking_mode
                        FROM race_distances rd
                        LEFT JOIN results res ON res.race_distance_id = rd.id
                            AND (res.status = 'finished'
                                 OR (rd.ranking_mode = 'distance' AND res.distance_achieved_km IS NOT NULL AND res.distance_achieved_km > 0))
                        WHERE rd.race_id = :raceId
                        GROUP BY rd.id
                        HAVING COUNT(res.id) > 0
                        ORDER BY (COALESCE(rd.ranking_mode, 'time') = 'time') DESC, rd.distance_km DESC
                        LIMIT 1
                        """)
                .param("raceId", raceId)
                .query((rs, rowNum) -> new FlagshipDistance(
                        rs.getObject("id", UUID.class),
                        rs.getString("label"),
                        rs.getString("ranking_mode")
                ))
                .optional()
                .orElse(null);
    }

    private List<WinnerMark> findWinners(UUID distanceId, String rankingMode) {
        String sql = "distance".equals(rankingMode)
                ? """
                        SELECT DISTINCT ON (run.gender)
                               run.gender,
                               CASE WHEN run.is_hidden THEN 'Hidden Runner' ELSE run.full_name END AS runner_name,
                               CASE WHEN run.is_hidden THEN NULL ELSE run.slug END AS runner_slug,
                               ROUND(res.distance_achieved_km, 2)::TEXT || ' km' AS display_mark
                        FROM results res
                        JOIN runners run ON run.id = res.runner_id
                        WHERE res.race_distance_id = :distanceId
                          AND run.gender IN ('M', 'F')
                          AND res.distance_achieved_km IS NOT NULL
                          AND res.distance_achieved_km > 0
                        ORDER BY run.gender ASC,
                                 res.distance_achieved_km DESC,
                                 res.finish_time_ms ASC NULLS LAST
                        """
                : """
                        SELECT DISTINCT ON (run.gender)
                               run.gender,
                               CASE WHEN run.is_hidden THEN 'Hidden Runner' ELSE run.full_name END AS runner_name,
                               CASE WHEN run.is_hidden THEN NULL ELSE run.slug END AS runner_slug,
                               format_duration_ms(res.finish_time_ms) AS display_mark
                        FROM results res
                        JOIN runners run ON run.id = res.runner_id
                        WHERE res.race_distance_id = :distanceId
                          AND run.gender IN ('M', 'F')
                          AND res.status = 'finished'
                          AND res.finish_time_ms IS NOT NULL
                          AND res.finish_time_ms > 0
                        ORDER BY run.gender ASC,
                                 res.finish_time_ms ASC
                        """;

        return jdbcClient.sql(sql)
                .param("distanceId", distanceId)
                .query((rs, rowNum) -> new WinnerMark(
                        rs.getString("gender"),
                        rs.getString("runner_name"),
                        rs.getString("runner_slug"),
                        rs.getString("display_mark")
                ))
                .list();
    }

    private static String toSurfaceBadge(String surfaceDb) {
        RaceSurface surface = RaceSurface.fromDbValue(surfaceDb);
        return switch (surface) {
            case ROAD -> "Road";
            case TRAIL -> "Trail";
            case TRACK -> "Track";
            case CROSS_COUNTRY -> "Cross Country";
        };
    }
}
