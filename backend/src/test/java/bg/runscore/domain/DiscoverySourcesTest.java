package bg.runscore.domain;

import bg.runscore.domain.discovery.DiscoveredRace;
import bg.runscore.domain.discovery.FiveKmRunDiscoverySource;
import bg.runscore.domain.discovery.TracksportCalendarDiscoverySource;
import bg.runscore.domain.model.RaceSurface;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DiscoverySourcesTest {

    @Test
    void parsesFiveKmRunSouthParkTitleCorrectly() {
        FiveKmRunDiscoverySource source = new FiveKmRunDiscoverySource();
        DiscoveredRace race = source.parseFiveKmTitle(
                "https://app.5kmrun.bg/5kmrun/result/3425",
                "Резултати — 5 км — Южен Парк — 21.11.2026 — бягане №671 — 5kmrun"
        );

        assertThat(race).isNotNull();
        assertThat(race.name()).isEqualTo("5kmrun Южен Парк №671");
        assertThat(race.city()).isEqualTo("Sofia");
        assertThat(race.surface()).isEqualTo(RaceSurface.ROAD);
        assertThat(race.distances()).hasSize(1);
        assertThat(race.distances().get(0).feedProviderKey()).isEqualTo("5kmrun");
    }

    @Test
    void parsesTracksportCalendarEventCards() {
        TracksportCalendarDiscoverySource source = new TracksportCalendarDiscoverySource();
        String sampleHtml = """
                <a href="https://tracksport.live/e/nikulden-trail-run-2026" class="event-card">
                  <div class="event-card-content">
                    <div class="event-date"><span>12 Dec 2026</span></div>
                    <h3 class="event-title">Nikulden Trail Run 2026</h3>
                    <div class="event-organiser"><span>Brown team</span></div>
                    <div class="event-location"><span>Горна Оряховица, Спортна зала</span></div>
                    <div class="event-routes">
                      <span class="route-badge-mini">11 km</span>
                      <span class="route-badge-mini">19 km</span>
                    </div>
                  </div>
                </a>
                """;

        List<DiscoveredRace> races = source.parseCalendarPage(sampleHtml);

        assertThat(races).hasSize(1);
        assertThat(races.get(0).name()).isEqualTo("Nikulden Trail Run 2026");
        assertThat(races.get(0).city()).isEqualTo("Горна Оряховица");
        assertThat(races.get(0).surface()).isEqualTo(RaceSurface.TRAIL);
        assertThat(races.get(0).distances()).extracting(DiscoveredRace.DiscoveredDistance::label)
                .containsExactly("11 km", "19 km");
    }
}
