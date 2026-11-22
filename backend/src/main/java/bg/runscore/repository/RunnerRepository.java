package bg.runscore.repository;

import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.Runner;
import bg.runscore.dto.RunnerHistoryDto;
import bg.runscore.dto.RunnerPbDto;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RunnerRepository {

    List<Runner> searchRunners(String query, String normalizedQuery);

    Optional<Runner> findBySlug(String slug);

    Optional<Runner> findByNormalizedNameAndBirthYear(String normalizedName, Integer birthYear);

    Runner createRunner(String slug, String fullName, String normalizedName, Gender gender, Integer birthYear, String club);

    void updatePrivacy(UUID runnerId, boolean hidden);

    List<RunnerPbDto> findPersonalBests(UUID runnerId);

    List<RunnerHistoryDto> findRaceHistory(UUID runnerId);
}
