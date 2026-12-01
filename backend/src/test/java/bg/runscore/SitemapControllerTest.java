package bg.runscore;

import bg.runscore.controller.SitemapController;
import bg.runscore.controller.SitemapController.SitemapEntry;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SitemapControllerTest {

    @Test
    void buildsValidXmlSitemapWithCorePagesRacesAndRunners() {
        LocalDate today = LocalDate.of(2026, 11, 27);
        String xml = SitemapController.buildSitemapXml(
                "https://runscore-bg.vercel.app/",
                today,
                List.of(new SitemapEntry("/races/sofia-marathon-2026", LocalDate.of(2026, 10, 11), "weekly", "0.8")),
                List.of(new SitemapEntry("/runners/ivan-petrov", LocalDate.of(2026, 11, 20), "monthly", "0.6"))
        );

        assertThat(xml)
                .startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
                .contains("<loc>https://runscore-bg.vercel.app/</loc>")
                .contains("<loc>https://runscore-bg.vercel.app/races</loc>")
                .contains("<loc>https://runscore-bg.vercel.app/rankings</loc>")
                .contains("<loc>https://runscore-bg.vercel.app/runners</loc>")
                .contains("<loc>https://runscore-bg.vercel.app/privacy</loc>")
                .contains("<loc>https://runscore-bg.vercel.app/terms</loc>")
                .contains("<loc>https://runscore-bg.vercel.app/races/sofia-marathon-2026</loc>")
                .contains("<lastmod>2026-10-11</lastmod>")
                .contains("<loc>https://runscore-bg.vercel.app/runners/ivan-petrov</loc>")
                .endsWith("</urlset>\n");
    }
}
