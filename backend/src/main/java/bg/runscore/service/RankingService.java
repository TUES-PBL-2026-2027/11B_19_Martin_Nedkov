package bg.runscore.service;

import bg.runscore.domain.model.Gender;
import bg.runscore.domain.ranking.PerformanceIndexCalculator;
import bg.runscore.domain.transliteration.BulgarianTransliterator;
import bg.runscore.dto.RankingEntryDto;
import bg.runscore.repository.RunnerRepository;
import bg.runscore.repository.RunnerRepository.FinishedResultRow;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Computes 3-year rolling Bulgarian running rankings ordered by RunHub Performance Index
 * (% of World Top-10 average), including fair Men + Women unified comparison and equivalent times.
 */
@Service
public class RankingService {

    private final RunnerRepository runnerRepository;

    public RankingService(RunnerRepository runnerRepository) {
        this.runnerRepository = runnerRepository;
    }

    public List<RankingEntryDto> getRankings(
            String genderFilter,
            String discipline,
            String equivDistanceKey,
            String searchQuery,
            int limit
    ) {
        List<FinishedResultRow> rows = runnerRepository.findFinishedResultsLastYears(3);

        // Track total finished races per runner over the last 3 years
        Map<UUID, Integer> raceCounts = new HashMap<>();
        for (FinishedResultRow row : rows) {
            raceCounts.merge(row.runnerId(), 1, Integer::sum);
        }

        String normDiscipline = discipline == null ? "all" : discipline.trim().toLowerCase();
        String normGender = genderFilter == null ? "" : genderFilter.trim().toUpperCase();
        String normQuery = searchQuery == null ? "" : searchQuery.trim().toLowerCase();
        String translitQuery = normQuery.isEmpty() ? "" : BulgarianTransliterator.normalizeName(normQuery);

        double targetDistKm = PerformanceIndexCalculator.resolveTargetDistanceKm(equivDistanceKey);
        String targetDistLabel = formatTargetLabel(targetDistKm);

        record Candidate(FinishedResultRow row, Gender gender, double performancePct) {
        }

        // Keep each runner's strongest official result matching the active filters
        Map<UUID, Candidate> bestPerRunner = new HashMap<>();

        for (FinishedResultRow row : rows) {
            if (!matchesDiscipline(row, normDiscipline)) {
                continue;
            }
            if (!normGender.isEmpty() && !normGender.equalsIgnoreCase(row.gender())) {
                continue;
            }
            if (!normQuery.isEmpty() && !matchesSearch(row, normQuery, translitQuery)) {
                continue;
            }

            Gender gender = Gender.fromDbValue(row.gender());
            double pct = PerformanceIndexCalculator.computePerformancePct(
                    gender,
                    row.distanceKm().doubleValue(),
                    row.elevationGainM(),
                    row.finishTimeMs()
            );
            if (pct <= 0.0) {
                continue;
            }

            Candidate existing = bestPerRunner.get(row.runnerId());
            if (existing == null || pct > existing.performancePct()) {
                bestPerRunner.put(row.runnerId(), new Candidate(row, gender, pct));
            }
        }

        List<Candidate> sorted = new ArrayList<>(bestPerRunner.values());
        sorted.sort(Comparator.comparingDouble(Candidate::performancePct).reversed()
                .thenComparing(c -> c.row().finishTimeMs()));

        int maxRows = Math.min(Math.max(limit, 1), 200);
        List<RankingEntryDto> result = new ArrayList<>(Math.min(maxRows, sorted.size()));

        int rank = 1;
        for (Candidate candidate : sorted) {
            if (result.size() >= maxRows) {
                break;
            }
            FinishedResultRow row = candidate.row();
            double pct = candidate.performancePct();
            Gender gender = candidate.gender();

            long oppGenderMs = PerformanceIndexCalculator.convertOppositeGenderTimeMs(
                    row.finishTimeMs(),
                    gender,
                    row.distanceKm().doubleValue()
            );
            long targetEquivMs = PerformanceIndexCalculator.equivalentTimeMs(pct, gender, targetDistKm);

            result.add(new RankingEntryDto(
                    rank++,
                    row.runnerSlug(),
                    row.runnerName(),
                    gender.getDbValue(),
                    row.club(),
                    row.city(),
                    row.raceSlug(),
                    row.raceName(),
                    row.startDate(),
                    row.distanceLabel(),
                    row.distanceKm(),
                    row.elevationGainM(),
                    row.surface(),
                    row.finishTimeFormatted(),
                    row.pacePerKm(),
                    pct,
                    PerformanceIndexCalculator.toIndexPoints(pct),
                    PerformanceIndexCalculator.tierLabel(pct),
                    PerformanceIndexCalculator.formatClockOrDash(oppGenderMs),
                    targetDistLabel,
                    PerformanceIndexCalculator.formatClockOrDash(targetEquivMs),
                    raceCounts.getOrDefault(row.runnerId(), 1)
            ));
        }

        return result;
    }

    private boolean matchesDiscipline(FinishedResultRow row, String discipline) {
        double km = row.distanceKm().doubleValue();
        return switch (discipline) {
            case "", "all" -> true;
            case "5k" -> km >= 4.5 && km <= 5.5 && !"trail".equalsIgnoreCase(row.surface());
            case "10k" -> km >= 9.0 && km <= 11.0;
            case "half" -> km >= 20.0 && km <= 22.5;
            case "marathon" -> km >= 40.0 && km <= 44.0;
            case "trail" -> "trail".equalsIgnoreCase(row.surface()) || km >= 25.0;
            default -> true;
        };
    }

    private boolean matchesSearch(FinishedResultRow row, String rawLower, String translitLower) {
        String name = row.runnerName() == null ? "" : row.runnerName().toLowerCase();
        String normName = BulgarianTransliterator.normalizeName(name);
        String club = row.club() == null ? "" : row.club().toLowerCase();
        String city = row.city() == null ? "" : row.city().toLowerCase();
        return name.contains(rawLower)
                || (!translitLower.isEmpty() && normName.contains(translitLower))
                || club.contains(rawLower)
                || city.contains(rawLower);
    }

    private String formatTargetLabel(double km) {
        if (Math.abs(km - 21.1) < 0.05) return "21.1 km";
        if (Math.abs(km - 42.2) < 0.05) return "42.2 km";
        return Math.round(km) + " km";
    }
}
