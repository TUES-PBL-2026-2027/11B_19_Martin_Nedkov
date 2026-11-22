package bg.runscore.domain;

import bg.runscore.domain.transliteration.BulgarianTransliterator;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BulgarianTransliteratorTest {

    @Test
    void matchesCyrillicAndLatinBulgarianNames() {
        assertThat(BulgarianTransliterator.normalizeName("Иван Петров"))
                .isEqualTo(BulgarianTransliterator.normalizeName("Ivan Petrov"))
                .isEqualTo("ivan petrov");

        assertThat(BulgarianTransliterator.normalizeName("  Георги   Щерев "))
                .isEqualTo("georgi shterev");

        assertThat(BulgarianTransliterator.toSlug("5kmrun Южен парк #612"))
                .isEqualTo("5kmrun-yuzhen-park-612");
    }
}
