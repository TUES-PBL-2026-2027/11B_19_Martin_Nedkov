package bg.runscore.service;

import bg.runscore.domain.importer.ParsedResultRow;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Orchestrates timing workflows: external result imports (via {@link TimingImporter} strategies)
 * and DIY live volunteer checkpoint recording.
 */
@Service
public class TimingService {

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
        Race race = raceRepository.findBySlug(raceSlug)
                .orElseThrow(() -> new ResourceNotFoundException("Race not found: " + raceSlug));

        RaceDistance distance = raceRepository.findDistanceById(request.raceDistanceId())
                .filter(d -> d.getRaceId().equals(race.getId()))
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Distance not found for race " + raceSlug + ": " + request.raceDistanceId()
                ));

        TimingImporter importer = importers.stream()
                .filter(i -> i.supports("csv"))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No CSV TimingImporter registered"));

        List<ParsedResultRow> rows = importer.parse(request.csvContent());
        return importParsedRows(raceSlug, distance.getId(), rows);
    }

    @Transactional
    public ImportCsvResponse importParsedRows(String raceSlug, UUID raceDistanceId, List<ParsedResultRow> rows) {
        int runnersCreated = 0;
        int resultsUpserted = 0;

        for (ParsedResultRow row : rows) {
            String normalizedName = BulgarianTransliterator.normalizeName(row.fullName());
            Optional<Runner> existing = runnerRepository.findByNormalizedNameAndBirthYear(
                    normalizedName, row.birthYear()
            );

            Runner runner;
            if (existing.isPresent()) {
                runner = existing.get();
            } else {
                String slug = buildUniqueRunnerSlug(row.fullName(), row.birthYear());
                runner = runnerRepository.createRunner(
                        slug,
                        row.fullName(),
                        normalizedName,
                        row.gender(),
                        row.birthYear(),
                        row.club()
                );
                runnersCreated++;
            }

            Long finishTimeMs = row.finishTime() != null ? row.finishTime().toMillis() : null;
            resultRepository.upsertResult(
                    raceDistanceId,
                    runner.getId(),
                    row.bibNumber(),
                    row.status(),
                    finishTimeMs,
                    row.category()
            );
            resultsUpserted++;
        }

        return new ImportCsvResponse(raceSlug, rows.size(), runnersCreated, resultsUpserted);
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
