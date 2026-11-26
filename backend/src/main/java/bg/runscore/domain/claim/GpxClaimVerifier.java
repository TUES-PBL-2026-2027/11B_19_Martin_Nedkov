package bg.runscore.domain.claim;

import bg.runscore.domain.importer.ResultSanityValidator;
import bg.runscore.domain.model.RaceTime;
import bg.runscore.dto.RunnerHistoryDto;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Pure domain verifier for watch-exported GPX files (Garmin, Coros, Suunto, Polar, Apple Watch, Strava).
 * Parses GPS trackpoints safely (with XXE disabled), computes Haversine distance & elapsed duration,
 * and cross-checks date, distance, and official finish time against a runner's recorded race history.
 */
public final class GpxClaimVerifier {

    private static final double EARTH_RADIUS_KM = 6371.0088;
    private static final ZoneId SOFIA_ZONE = ZoneId.of("Europe/Sofia");
    private static final int MIN_TRACKPOINTS = 10;
    private static final double MIN_TRACK_KM = 1.0;

    private GpxClaimVerifier() {
    }

    public record TrackPoint(double lat, double lon, Instant timestamp) {
    }

    public record GpxTrackSummary(
            LocalDate startDate,
            double distanceKm,
            long elapsedMs,
            int trackPointCount
    ) {
        public String formattedSummary() {
            String time = RaceTime.ofMillis(Math.max(1000L, elapsedMs)).formatClock();
            return String.format("%s · %.2f km · %s (%d GPS pts)", startDate, distanceKm, time, trackPointCount);
        }
    }

    public record GpxVerificationResult(
            boolean matched,
            String matchedRaceName,
            GpxTrackSummary trackSummary,
            String message
    ) {
    }

    public static GpxTrackSummary parseGpx(String gpxXml) {
        if (gpxXml == null || gpxXml.isBlank()) {
            throw new IllegalArgumentException("Uploaded GPX file is empty");
        }
        if (gpxXml.length() > 8_000_000) {
            throw new IllegalArgumentException("GPX file is too large (maximum 8 MB)");
        }

        List<TrackPoint> points = new ArrayList<>();
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            factory.setNamespaceAware(true);

            DocumentBuilder builder = factory.newDocumentBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(gpxXml.trim())));
            NodeList nodes = doc.getElementsByTagNameNS("*", "trkpt");
            if (nodes.getLength() == 0) {
                nodes = doc.getElementsByTagName("trkpt");
            }

            for (int i = 0; i < nodes.getLength(); i++) {
                Element el = (Element) nodes.item(i);
                String latStr = el.getAttribute("lat");
                String lonStr = el.getAttribute("lon");
                if (latStr == null || latStr.isBlank() || lonStr == null || lonStr.isBlank()) {
                    continue;
                }
                double lat = Double.parseDouble(latStr.trim());
                double lon = Double.parseDouble(lonStr.trim());
                if (lat < -90.0 || lat > 90.0 || lon < -180.0 || lon > 180.0) {
                    continue;
                }

                String timeText = extractChildText(el, "time");
                if (timeText == null || timeText.isBlank()) {
                    continue;
                }
                Instant ts = parseTimestamp(timeText.trim());
                if (ts != null) {
                    points.add(new TrackPoint(lat, lon, ts));
                }
            }
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid GPX XML file — please upload an unmodified .gpx export from your GPS watch or app");
        }

        if (points.size() < MIN_TRACKPOINTS) {
            throw new IllegalArgumentException(
                    "GPX file must contain at least " + MIN_TRACKPOINTS + " timestamped GPS trackpoints (found " + points.size() + ")"
            );
        }

        points.sort(Comparator.comparing(TrackPoint::timestamp));

        double totalKm = 0.0;
        for (int i = 1; i < points.size(); i++) {
            TrackPoint prev = points.get(i - 1);
            TrackPoint curr = points.get(i);
            double segKm = haversineKm(prev.lat(), prev.lon(), curr.lat(), curr.lon());
            // Ignore single-point GPS teleports (> 200 m jump in <= 2 seconds)
            long dtSec = Math.max(1L, Duration.between(prev.timestamp(), curr.timestamp()).toSeconds());
            if (segKm <= 0.5 || (segKm / dtSec) <= 0.015) {
                totalKm += segKm;
            }
        }

        long elapsedMs = Duration.between(points.get(0).timestamp(), points.get(points.size() - 1).timestamp()).toMillis();
        if (elapsedMs <= 0) {
            throw new IllegalArgumentException("GPX timestamps must span a positive activity duration");
        }
        if (totalKm < MIN_TRACK_KM) {
            throw new IllegalArgumentException("GPX activity distance is too short (" + String.format("%.2f", totalKm) + " km)");
        }

        BigDecimal distBd = BigDecimal.valueOf(totalKm);
        if (!ResultSanityValidator.isPlausibleRunningTime(distBd, RaceTime.ofMillis(elapsedMs))) {
            throw new IllegalArgumentException(
                    "GPX average speed is faster than human running pace — please upload a running activity, not cycling"
            );
        }

        LocalDate startDate = points.get(0).timestamp().atZone(SOFIA_ZONE).toLocalDate();
        return new GpxTrackSummary(startDate, totalKm, elapsedMs, points.size());
    }

    public static GpxVerificationResult verifyAgainstHistory(String gpxXml, List<RunnerHistoryDto> history) {
        GpxTrackSummary summary = parseGpx(gpxXml);
        if (history == null || history.isEmpty()) {
            return new GpxVerificationResult(
                    false,
                    null,
                    summary,
                    "This profile has no official race history yet to match a GPX file against."
            );
        }

        for (RunnerHistoryDto race : history) {
            if (race == null || race.startDate() == null || race.distanceKm() == null) {
                continue;
            }
            LocalDate raceDate = race.startDate().atZoneSameInstant(SOFIA_ZONE).toLocalDate();
            long dayDiff = Math.abs(ChronoUnit.DAYS.between(summary.startDate(), raceDate));
            if (dayDiff > 1) {
                continue;
            }

            double officialKm = race.distanceKm().doubleValue();
            double distToleranceKm = Math.max(0.8, officialKm * 0.12);
            if (Math.abs(summary.distanceKm() - officialKm) > distToleranceKm) {
                continue;
            }

            if (race.finishTimeFormatted() != null && !race.finishTimeFormatted().isBlank()) {
                try {
                    long officialMs = RaceTime.parse(race.finishTimeFormatted()).toMillis();
                    long timeToleranceMs = Math.max(5L * 60_000L, Math.round(officialMs * 0.08));
                    if (Math.abs(summary.elapsedMs() - officialMs) > timeToleranceMs) {
                        continue;
                    }
                } catch (IllegalArgumentException ignored) {
                    // Fallback to date + distance if unparseable
                }
            }

            return new GpxVerificationResult(
                    true,
                    race.raceName(),
                    summary,
                    "Matched official race: " + race.raceName() + " (" + summary.formattedSummary() + ")"
            );
        }

        return new GpxVerificationResult(
                false,
                null,
                summary,
                "GPX track (" + summary.formattedSummary() + ") did not match the date, distance, and finish time of any official race on this profile."
        );
    }

    private static String extractChildText(Element parent, String localName) {
        NodeList children = parent.getElementsByTagNameNS("*", localName);
        if (children.getLength() == 0) {
            children = parent.getElementsByTagName(localName);
        }
        return children.getLength() > 0 ? children.item(0).getTextContent() : null;
    }

    private static Instant parseTimestamp(String value) {
        try {
            return Instant.parse(value);
        } catch (Exception ignored) {
            try {
                return OffsetDateTime.parse(value).toInstant();
            } catch (Exception ignored2) {
                return null;
            }
        }
    }

    private static double haversineKm(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return EARTH_RADIUS_KM * c;
    }
}
