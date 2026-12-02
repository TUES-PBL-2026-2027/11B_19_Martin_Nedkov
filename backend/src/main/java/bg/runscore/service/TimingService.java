package bg.runscore.service;

import bg.runscore.domain.importer.ParsedResultRow;
import bg.runscore.domain.importer.ResultSanityValidator;
import bg.runscore.domain.importer.TimingImporter;
import bg.runscore.domain.model.Checkpoint;
import bg.runscore.domain.model.Race;
import bg.runscore.domain.model.RaceDistance;
import bg.runscore.domain.model.RaceTime;
import bg.runscore.domain.model.ResultStatus;
import bg.runscore.domain.model.Runner;
import bg.runscore.domain.transliteration.BulgarianTransliterator;
import bg.runscore.dto.ImportCsvRequest;
import bg.runscore.dto.ImportCsvResponse;
import bg.runscore.dto.LiveStandingDto;
import bg.runscore.dto.RecordSplitRequest;
import bg.runscore.repository.RaceRepository;
import bg.runscore.repository.ResultRepository;
import bg.runscore.repository.RunnerRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Orchestrates timing workflows: external result imports (via {@link TimingImporter} strategies)
 * and DIY live volunteer checkpoint recording.
 */
@Service
public class TimingService {

    private static final Logger log = LoggerFactory.getLogger(TimingService.class);

    private final RaceRepository raceRepository;
    private final RunnerRepository runnerRepository;
    private final ResultRepository resultRepository;
    private final List<TimingImporter> importers;

    public TimingService(
            RaceRepository raceRepository,
            RunnerRepository runnerRepository,
            ResultRepository resultRepository,
            List<TimingImporter> importers
    ) {
        this.raceRepository = raceRepository;
        this.runnerRepository = runnerRepository;
        this.resultRepository = resultRepository;
        this.importers = importers;
    }

    @Transactional
    public ImportCsvResponse importCsvResults(String raceSlug, ImportCsvRequest request) {
        RaceDistance distance = resolveRaceDistance(raceSlug, request.raceDistanceId());
        TimingImporter importer = resolveImporter("csv");
        List<ParsedResultRow> rows = importer.parse(request.csvContent());
        return importParsedRows(raceSlug, distance.getId(), rows);
    }

    @Transactional
    public ImportCsvResponse importPdfResults(String raceSlug, UUID raceDistanceId, byte[] pdfBytes) {
        return importResultsByFormat(raceSlug, raceDistanceId, "pdf", pdfBytes);
    }

    /**
     * Format-agnostic import entry point (Open/Closed Principle): dispatches to any registered
     * {@link TimingImporter} supporting {@code format} without modifying {@link TimingService}.
     */
    @Transactional
    public ImportCsvResponse importResultsByFormat(String raceSlug, UUID raceDistanceId, String format, byte[] rawBytes) {
        RaceDistance distance = resolveRaceDistance(raceSlug, raceDistanceId);
        TimingImporter importer = resolveImporter(format);
        List<ParsedResultRow> rows = importer.parseBytes(rawBytes);
        return importParsedRows(raceSlug, distance.getId(), rows);
    }

    private RaceDistance resolveRaceDistance(String raceSlug, UUID raceDistanceId) {
        Race race = raceRepository.findBySlug(raceSlug)
                .orElseThrow(() -> new ResourceNotFoundException("Race not found: " + raceSlug));
        return raceRepository.findDistanceById(raceDistanceId)
                .filter(d -> d.getRaceId().equals(race.getId()))
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Distance not found for race " + raceSlug + ": " + raceDistanceId
                ));
    }

    private TimingImporter resolveImporter(String format) {
        return importers.stream()
                .filter(i -> i.supports(format))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No TimingImporter registered for format: " + format));
    }

    @Transactional
    public ImportCsvResponse importParsedRows(String raceSlug, UUID raceDistanceId, List<ParsedResultRow> rows) {
        return importParsedRows(raceSlug, raceDistanceId, rows, false);
    }

    @Transactional
    public ImportCsvResponse importParsedRows(
            String raceSlug,
            UUID raceDistanceId,
            List<ParsedResultRow> rows,
            boolean replaceExisting
    ) {
        RaceDistance distance = raceRepository.findDistanceById(raceDistanceId).orElse(null);
        BigDecimal distanceKm = distance != null ? distance.getDistanceKm() : null;
        String distanceLabel = distance != null ? distance.getLabel() : null;
        boolean isDistanceRanked = distance != null && distance.isDistanceRanked();
        int currentYear = LocalDate.now().getYear();

        int runnersCreated = 0;
        int resultsUpserted = 0;
        int skippedImplausible = 0;

        // Batch sanity circuit breaker: if >50% of finished rows fail running sanity checks
        // (e.g. a disguised cycling / Gran Fondo race or a 10x-misparsed distance), abort the
        // entire batch rather than polluting the leaderboard with only the slowest tail riders!
        int totalFinishedInBatch = 0;
        int rejectedFinishedInBatch = 0;
        long fastestValidMs = Long.MAX_VALUE;
        for (ParsedResultRow row : rows) {
            boolean hasResultMetric = isDistanceRanked
                    ? (row.distanceAchievedKm() != null || row.finishTime() != null)
                    : row.finishTime() != null;
            if (hasResultMetric) {
                if (ResultSanityValidator.isAnonymousPlaceholderName(row.fullName())
                        || ResultSanityValidator.isMinorResult(
                                row.fullName(), distanceLabel, row.category(), sanitizeBirthYear(row.birthYear()), currentYear)) {
                    continue;
                }
                totalFinishedInBatch++;
                boolean plausible = isDistanceRanked
                        ? ResultSanityValidator.isPlausibleDistanceAchieved(row.distanceAchievedKm(), row.finishTime())
                        : ResultSanityValidator.isPlausibleRunningTime(distanceKm, row.gender(), row.finishTime());
                if (ResultSanityValidator.isNonRunningRoute(row.category()) || !plausible) {
                    rejectedFinishedInBatch++;
                } else if (row.finishTime() != null) {
                    fastestValidMs = Math.min(fastestValidMs, row.finishTime().toMillis());
                }
            }
        }
        if (totalFinishedInBatch >= 10 && rejectedFinishedInBatch * 2 > totalFinishedInBatch) {
            log.warn("[SanityGate] Aborting batch for {} ({} km, mode={}): {}/{} rows failed running sanity checks.",
                    raceSlug, distanceKm, isDistanceRanked ? "distance" : "time", rejectedFinishedInBatch, totalFinishedInBatch);
            return new ImportCsvResponse(raceSlug, rows.size(), 0, 0);
        }
        if (!isDistanceRanked && totalFinishedInBatch >= 5 && fastestValidMs < Long.MAX_VALUE
                && !ResultSanityValidator.isPlausibleWinnerTime(distanceKm, fastestValidMs)) {
            log.warn("[SanityGate] Aborting batch for {} ({} km): fastest finisher time ({} ms) is implausibly slow for a fixed-distance race.",
                    raceSlug, distanceKm, fastestValidMs);
            return new ImportCsvResponse(raceSlug, rows.size(), 0, 0);
        }

        record ValidatedImportRow(ParsedResultRow row, Runner runner) {
        }
        List<ValidatedImportRow> validated = new ArrayList<>(rows.size());
        Set<UUID> validRunnerIds = new LinkedHashSet<>();

        for (ParsedResultRow row : rows) {
            Integer safeBirthYear = sanitizeBirthYear(row.birthYear());
            boolean plausible = isDistanceRanked
                    ? ResultSanityValidator.isPlausibleDistanceAchieved(row.distanceAchievedKm(), row.finishTime())
                    : ResultSanityValidator.isPlausibleRunningTime(distanceKm, row.gender(), row.finishTime());
            if (ResultSanityValidator.isAnonymousPlaceholderName(row.fullName())
                    || ResultSanityValidator.isMinorResult(row.fullName(), distanceLabel, row.category(), safeBirthYear, currentYear)
                    || ResultSanityValidator.isNonRunningRoute(row.category())
                    || !plausible) {
                skippedImplausible++;
                continue;
            }

            String normalizedName = BulgarianTransliterator.normalizeName(row.fullName());
            Optional<Runner> existing = runnerRepository.findBestMatch(
                    normalizedName, row.gender(), safeBirthYear
            );

            Runner runner;
            if (existing.isPresent()) {
                runner = existing.get();
            } else {
                String slug = buildUniqueRunnerSlug(row.fullName(), safeBirthYear);
                runner = runnerRepository.createRunner(
                        slug,
                        row.fullName(),
                        normalizedName,
                        row.gender(),
                        safeBirthYear,
                        sanitizeClub(row.club())
                );
                runnersCreated++;
            }

            String overrideNat = ResultSanityValidator.findKnownForeignNationalityOverride(normalizedName);
            if (overrideNat != null) {
                runnerRepository.overrideNationality(runner.getId(), overrideNat);
            } else if (row.nationality() != null) {
                String normalizedNat = ResultSanityValidator.normalizeNationality(row.nationality());
                if (normalizedNat != null) {
                    runnerRepository.updateNationalityIfMissing(runner.getId(), normalizedNat);
                }
            }

            validated.add(new ValidatedImportRow(row, runner));
            validRunnerIds.add(runner.getId());
        }

        if (replaceExisting && !validRunnerIds.isEmpty()) {
            int existingCount = resultRepository.countResultsByDistance(raceDistanceId);
            if (existingCount >= 20 && validRunnerIds.size() * 2 < existingCount) {
                log.warn("[Reconcile] Skipping stale-result prune for {} ({}): incoming {} finishers is <50% of existing {} rows.",
                        raceSlug, distanceLabel, validRunnerIds.size(), existingCount);
            } else {
                int removed = resultRepository.deleteResultsNotInRunnerSet(raceDistanceId, validRunnerIds);
                if (removed > 0) {
                    log.info("[Reconcile] Pruned {} stale/DSQ/DNF results from {} ({})",
                            removed, raceSlug, distanceLabel);
                }
            }
        }

        for (ValidatedImportRow item : validated) {
            ParsedResultRow row = item.row();
            Long finishTimeMs = row.finishTime() != null ? row.finishTime().toMillis() : null;
            resultRepository.upsertResult(
                    raceDistanceId,
                    item.runner().getId(),
                    row.bibNumber(),
                    row.status(),
                    finishTimeMs,
                    row.category(),
                    isDistanceRanked ? row.distanceAchievedKm() : null,
                    isDistanceRanked ? row.lapsCompleted() : null
            );
            resultsUpserted++;
        }

        if (skippedImplausible > 0) {
            log.info("[SanityGate] Skipped {} implausible/non-running result rows for race {} ({} km)",
                    skippedImplausible, raceSlug, distanceKm);
        }

        return new ImportCsvResponse(raceSlug, rows.size(), runnersCreated, resultsUpserted);
    }

    /**
     * Lightweight, non-transactional nationality backfill for existing runners.
     * Updates only {@code runners.nationality} when missing so a single result row conflict
     * can never roll back an entire race's nationality tags.
     */
    public int backfillNationalities(List<ParsedResultRow> rows) {
        if (rows == null || rows.isEmpty()) {
            return 0;
        }
        int updated = 0;
        for (ParsedResultRow row : rows) {
            if (ResultSanityValidator.isAnonymousPlaceholderName(row.fullName())) {
                continue;
            }
            Integer safeBirthYear = sanitizeBirthYear(row.birthYear());
            String normalizedName = BulgarianTransliterator.normalizeName(row.fullName());
            String overrideNat = ResultSanityValidator.findKnownForeignNationalityOverride(normalizedName);
            String normalizedNat = overrideNat != null
                    ? overrideNat
                    : ResultSanityValidator.normalizeNationality(row.nationality());
            if (normalizedNat == null) {
                continue;
            }
            Optional<Runner> existing = runnerRepository.findBestMatch(normalizedName, row.gender(), safeBirthYear);
            if (existing.isEmpty() && safeBirthYear != null) {
                existing = runnerRepository.findBestMatch(normalizedName, row.gender(), null);
            }
            if (existing.isPresent()) {
                if (overrideNat != null) {
                    runnerRepository.overrideNationality(existing.get().getId(), overrideNat);
                } else {
                    runnerRepository.updateNationalityIfMissing(existing.get().getId(), normalizedNat);
                }
                updated++;
            }
        }
        return updated;
    }

    @Transactional
    public List<LiveStandingDto> recordLiveSplit(String raceSlug, RecordSplitRequest request) {
        Race race = raceRepository.findBySlug(raceSlug)
                .orElseThrow(() -> new ResourceNotFoundException("Race not found: " + raceSlug));

        Checkpoint checkpoint = raceRepository.findCheckpointById(request.checkpointId())
                .orElseThrow(() -> new ResourceNotFoundException("Checkpoint not found: " + request.checkpointId()));

        RaceDistance distance = raceRepository.findDistanceById(checkpoint.getRaceDistanceId())
                .filter(d -> d.getRaceId().equals(race.getId()))
                .orElseThrow(() -> new IllegalArgumentException("Checkpoint does not belong to race: " + raceSlug));

        UUID resultId = resultRepository.findResultIdByDistanceAndBib(distance.getId(), request.bibNumber())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No runner with bib '" + request.bibNumber() + "' found in " + distance.getLabel()
                ));

        OffsetDateTime now = OffsetDateTime.now();
        long elapsedMs;
        if (request.elapsedTime() != null && !request.elapsedTime().isBlank()) {
            elapsedMs = RaceTime.parse(request.elapsedTime()).toMillis();
        } else {
            OffsetDateTime startTime = distance.getStartTime() != null ? distance.getStartTime() : race.getStartDate();
            long computed = Duration.between(startTime, now).toMillis();
            if (computed <= 0) {
                throw new IllegalArgumentException(
                        "Race has not started yet — provide a manual elapsedTime (e.g. 01:15:30) for testing."
                );
            }
            elapsedMs = computed;
        }

        resultRepository.upsertSplitEvent(resultId, checkpoint.getId(), now, elapsedMs);

        if (resultRepository.isLastCheckpoint(distance.getId(), checkpoint.getId())) {
            resultRepository.markResultStatusAndFinishTime(resultId, ResultStatus.FINISHED, elapsedMs);
        } else {
            resultRepository.markResultStatusAndFinishTime(resultId, ResultStatus.RUNNING, null);
        }

        return resultRepository.findLiveStandings(raceSlug, distance.getId());
    }

    private Integer sanitizeBirthYear(Integer birthYear) {
        if (birthYear == null || birthYear < 1920 || birthYear > 2025) {
            return null;
        }
        return birthYear;
    }

    private String sanitizeClub(String rawClub) {
        if (rawClub == null || rawClub.isBlank()) {
            return null;
        }
        String trimmed = rawClub.trim();
        String lower = trimmed.toLowerCase();
        if (lower.equals("5kmrun bulgaria") || lower.equals("5kmrun")
                || lower.equals("tracksport.live") || lower.equals("runbg trail series")
                || lower.equals("raceresult") || lower.equals("my.raceresult.com")
                || lower.equals("-") || lower.equals("n/a") || lower.equals("няма")) {
            return null;
        }
        return trimmed;
    }

    private String buildUniqueRunnerSlug(String fullName, Integer birthYear) {
        String base = BulgarianTransliterator.toSlug(fullName);
        if (birthYear != null) {
            base = base + "-" + birthYear;
        }
        if (runnerRepository.findBySlug(base).isEmpty()) {
            return base;
        }
        return base + "-" + UUID.randomUUID().toString().substring(0, 6);
    }
}
