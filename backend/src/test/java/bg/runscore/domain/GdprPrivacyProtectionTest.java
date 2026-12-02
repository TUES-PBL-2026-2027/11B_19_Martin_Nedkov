package bg.runscore.domain;

import bg.runscore.domain.importer.ResultSanityValidator;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GdprPrivacyProtectionTest {

    @Test
    void flagsYouthAndKidsCategoriesAcrossBulgarianAndEnglishLabels() {
        assertThat(ResultSanityValidator.isYouthOrKidsCategory("Kids 1km")).isTrue();
        assertThat(ResultSanityValidator.isYouthOrKidsCategory("Детско бягане 800м")).isTrue();
        assertThat(ResultSanityValidator.isYouthOrKidsCategory("Деца до 12 г.")).isTrue();
        assertThat(ResultSanityValidator.isYouthOrKidsCategory("Юноши и девойки")).isTrue();
        assertThat(ResultSanityValidator.isYouthOrKidsCategory("U18")).isTrue();
        assertThat(ResultSanityValidator.isYouthOrKidsCategory("U16 Girls")).isTrue();
        assertThat(ResultSanityValidator.isYouthOrKidsCategory("U10")).isTrue();
        assertThat(ResultSanityValidator.isYouthOrKidsCategory("М16")).isTrue();
        assertThat(ResultSanityValidator.isYouthOrKidsCategory("F14")).isTrue();
        assertThat(ResultSanityValidator.isYouthOrKidsCategory("Под 18")).isTrue();
        assertThat(ResultSanityValidator.isYouthOrKidsCategory("<18")).isTrue();
    }

    @Test
    void doesNotFlagAdultAgeCategoriesAsMinors() {
        assertThat(ResultSanityValidator.isYouthOrKidsCategory("M18-29")).isFalse();
        assertThat(ResultSanityValidator.isYouthOrKidsCategory("F18-39")).isFalse();
        assertThat(ResultSanityValidator.isYouthOrKidsCategory("18+")).isFalse();
        assertThat(ResultSanityValidator.isYouthOrKidsCategory("M20-29")).isFalse();
        assertThat(ResultSanityValidator.isYouthOrKidsCategory("F40-49")).isFalse();
        assertThat(ResultSanityValidator.isYouthOrKidsCategory("10 km")).isFalse();
        assertThat(ResultSanityValidator.isYouthOrKidsCategory(null)).isFalse();
    }

    @Test
    void checksMinorBirthYearAndCombinedResultFilter() {
        assertThat(ResultSanityValidator.isMinorBirthYear(2012, 2026)).isTrue();
        assertThat(ResultSanityValidator.isMinorBirthYear(2009, 2026)).isTrue();
        assertThat(ResultSanityValidator.isMinorBirthYear(2008, 2026)).isFalse();
        assertThat(ResultSanityValidator.isMinorBirthYear(1992, 2026)).isFalse();
        assertThat(ResultSanityValidator.isMinorBirthYear(null, 2026)).isFalse();

        assertThat(ResultSanityValidator.isMinorResult("Детски крос", "Open", 1995, 2026)).isTrue();
        assertThat(ResultSanityValidator.isMinorResult("5 km", "M18-29", 2005, 2026)).isFalse();
        assertThat(ResultSanityValidator.isMinorResult("5 km", "Open", 2011, 2026)).isTrue();
    }

    @Test
    void exemptsOwnerProfileFromMinorFilterWhileFilteringOthers() {
        assertThat(ResultSanityValidator.isMinorResult("Мартин Недков", "5 km", "U18", 2009, 2026)).isFalse();
        assertThat(ResultSanityValidator.isMinorResult("Martin Nedkov", "5 km", "U18", 2009, 2026)).isFalse();
        assertThat(ResultSanityValidator.isMinorResult("Иван Петров", "5 km", "U18", 2009, 2026)).isTrue();
    }
}
