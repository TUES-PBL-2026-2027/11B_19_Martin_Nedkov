package bg.runscore.domain.sync;

import bg.runscore.domain.importer.ParsedResultRow;
import bg.runscore.domain.importer.ResultSanityValidator;
import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.RaceTime;
import bg.runscore.domain.model.ResultStatus;
import bg.runscore.domain.transliteration.BulgarianTransliterator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Official timing adapter for my.raceresult.com (used by Race Timing BG / Run Bulgaria,
 * Sofia Marathon, Varna Marathon, Plovdiv Marathon, Balkan Cross Country Championships, etc.).
 * Accepts either a direct /results/list JSON URL or a standard https://my.raceresult.com/{eventId}/results
 * URL (with optional #contest={id[,id2...]}&list={name} fragment).
 */
@Component
public class RaceResultFeedProvider implements TimingFeedProvider {

    private static final Pattern EVENT_ID_PATTERN = Pattern.compile("/(\\d{4,8})(?:/|$)");
    private static final Pattern CLOCK_TIME_PATTERN = Pattern.compile("^\\d{1,2}:\\d{2}(?::\\d{2})?(?:[.,]\\d{1,3})?$");
    private static final Pattern YEAR_PATTERN = Pattern.compile("^(19[2-9]\\d|20[0-1]\\d|202[0-3])$");
    private static final Pattern DIGITS_ONLY = Pattern.compile("^\\d{1,6}$");
    private static final Pattern HASH_KEY_PATTERN = Pattern.compile("^#(\\d+)_(.*)$");

    private static final Set<String> GENERIC_NON_CONTEST_LABELS = Set.of(
            "male", "female", "men", "women", "m", "f", "мъже", "жени",
            "finished", "finish", "dns", "dnf", "dsq", "overall", "all"
    );

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public RaceResultFeedProvider(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(12))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public String getProviderKey() {
        return "my-raceresult";
    }

    @Override
    public String getDisplayName() {
        return "my.raceresult.com Official Results";
    }

    @Override
    public String getDescription() {
        return "Pulls official finishers from my.raceresult.com events (Race Timing BG, Sofia/Varna/Plovdiv Marathons, Run Bulgaria).";
    }

    @Override
    public boolean requiresSourceUrl() {
        return true;
    }

    @Override
    public SyncPayload fetchUpdates(SyncContext context) {
        String url = context.sourceUrl();
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("my.raceresult.com provider requires an event or results list URL");
        }
        URI uri = URI.create(url.trim());
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        if (!host.endsWith("raceresult.com")) {
            throw new IllegalArgumentException("URL must point to raceresult.com");
        }

        try {
            List<ParsedResultRow> rows;
            String lowerPath = uri.getPath() == null ? "" : uri.getPath().toLowerCase(Locale.ROOT);
            if (lowerPath.contains("/results/list") || lowerPath.contains("/rrpublish/data/list")) {
                String dataJson = httpGet(uri);
                rows = parseResultListJson(dataJson);
            } else {
                rows = fetchRowsFromEventPage(uri);
            }

            return new SyncPayload(
                    rows,
                    List.of(),
                    "Synced " + rows.size() + " official finishers from my.raceresult.com (" + uri.getPath() + ")"
            );
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("my.raceresult.com sync interrupted", ex);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to fetch my.raceresult.com results: " + ex.getMessage(), ex);
        }
    }

    private List<ParsedResultRow> fetchRowsFromEventPage(URI eventUri) throws IOException, InterruptedException {
        Matcher idMatcher = EVENT_ID_PATTERN.matcher(eventUri.getPath() == null ? "" : eventUri.getPath());
        if (!idMatcher.find()) {
            throw new IllegalArgumentException("Could not find numeric RaceResult event ID in URL: " + eventUri);
        }
        String eventId = idMatcher.group(1);
        String fragment = eventUri.getFragment() == null ? "" : eventUri.getFragment();
        String requestedContestRaw = extractFragmentParam(fragment, "contest");
        String requestedList = extractFragmentParam(fragment, "list");

        URI configUri = URI.create(
                "https://my.raceresult.com/" + eventId + "/results/config?lang=en"
        );
        String configJson = httpGet(configUri);
        JsonNode config = objectMapper.readTree(configJson);

        String key = config.path("key").asText("");
        if (key.isBlank()) {
            throw new IllegalStateException("Could not read public RaceResult key for event " + eventId);
        }

        String serverHost = config.path("server").asText("").trim();
        String baseUrl = serverHost.isEmpty()
                ? "https://my.raceresult.com"
                : (serverHost.startsWith("http") ? serverHost : "https://" + serverHost);

        Map<String, String> contestNamesById = extractContestNames(config);
        Set<String> requestedContestIds = parseRequestedContestIds(requestedContestRaw);

        // Group requested contests by the chosen result list so Contest="0" combined lists
        // are fetched only once using the list's own Contest parameter (avoids RaceResult "list not found").
        Map<String, ListFetchBatch> batchesByList = new LinkedHashMap<>();
        if (requestedContestIds.isEmpty()) {
            SelectedList sel = (requestedList != null && !requestedList.isBlank())
                    ? new SelectedList(requestedList, "0")
                    : pickBestResultList(config, "0");
            batchesByList.put(sel.name(), new ListFetchBatch(sel.name(), sel.contestParam(), new LinkedHashSet<>()));
        } else {
            for (String cid : requestedContestIds) {
                SelectedList sel = (requestedList != null && !requestedList.isBlank())
                        ? new SelectedList(requestedList, cid)
                        : pickBestResultList(config, cid);
                batchesByList.computeIfAbsent(
                        sel.name(),
                        k -> new ListFetchBatch(sel.name(), sel.contestParam(), new LinkedHashSet<>())
                ).requestedContests().add(cid);
            }
        }

        List<ParsedResultRow> combined = new ArrayList<>();
        Set<String> seenRunners = new HashSet<>();
        Set<String> seenBibs = new HashSet<>();

        for (ListFetchBatch batch : batchesByList.values()) {
            String listName = batch.listName();
            Set<String> batchContests = batch.requestedContests();
            String contestQueryParam = "0".equals(batch.listContestParam())
                    ? "0"
                    : (batchContests.size() == 1 ? batchContests.iterator().next() : batch.listContestParam());

            String encodedList = URLEncoder.encode(listName, StandardCharsets.UTF_8);
            String encodedKey = URLEncoder.encode(key, StandardCharsets.UTF_8);
            URI listUri = URI.create(
                    baseUrl + "/" + eventId
                            + "/results/list?key=" + encodedKey
                            + "&listname=" + encodedList
                            + "&page=results&contest=" + URLEncoder.encode(contestQueryParam, StandardCharsets.UTF_8)
                            + "&r=all&l=0"
            );
            String dataJson = httpGet(listUri);
            List<ParsedResultRow> parsed = parseResultListJson(dataJson, batchContests, contestNamesById);
            for (ParsedResultRow row : parsed) {
                String norm = BulgarianTransliterator.normalizeName(row.fullName());
                if (norm.isEmpty() || !seenRunners.add(norm)) {
                    continue;
                }
                String safeBib = (row.bibNumber() != null && seenBibs.add(row.bibNumber())) ? row.bibNumber() : null;
                combined.add(new ParsedResultRow(
                        safeBib,
                        row.fullName(),
                        row.gender(),
                        row.birthYear(),
                        row.club(),
                        row.category(),
                        row.status(),
                        row.finishTime(),
                        row.distanceAchievedKm(),
                        row.lapsCompleted(),
                        row.nationality()
                ));
            }
        }

        if (combined.isEmpty()) {
            throw new IllegalStateException("No finished runner rows found in my.raceresult.com payload.");
        }
        return combined;
    }

    private Map<String, String> extractContestNames(JsonNode config) {
        Map<String, String> map = new LinkedHashMap<>();
        JsonNode contests = config.path("contests");
        if (contests.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> fields = contests.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                String label = entry.getValue().asText("").trim();
                if (!label.isEmpty()) {
                    map.put(entry.getKey().trim(), label);
                }
            }
        }
        return map;
    }

    private Set<String> parseRequestedContestIds(String raw) {
        Set<String> ids = new LinkedHashSet<>();
        if (raw == null || raw.isBlank()) {
            return ids;
        }
        for (String part : raw.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty() && !"0".equals(trimmed)) {
                ids.add(trimmed);
            }
        }
        return ids;
    }

    public SelectedList pickBestResultList(JsonNode config, String contestId) {
        JsonNode lists = config.path("Tab").path("Config").path("Lists");
        if (!lists.isArray()) {
            lists = config.path("lists");
        }
        if (!lists.isArray() || lists.isEmpty()) {
            return new SelectedList("Result Lists|Overall", "0");
        }

        SelectedList runnerSpecific = null;
        SelectedList bestForContest = null;
        SelectedList fallbackForContest = null;
        SelectedList anyVisible = null;

        for (JsonNode item : lists) {
            String name = item.path("Name").asText(item.path("name").asText("")).trim();
            if (name.isEmpty()) continue;
            String mode = item.path("Mode").asText("").trim().toLowerCase(Locale.ROOT);
            String format = item.path("Format").asText("V");
            if ("hidden".equals(mode) || (!format.isEmpty() && !format.contains("V"))) {
                continue;
            }
            String showAs = item.path("ShowAs").asText("").trim().toLowerCase(Locale.ROOT);
            String lower = (name + " " + showAs).toLowerCase(Locale.ROOT);
            String itemContest = item.path("Contest").asText("0").trim();
            if (itemContest.isEmpty()) itemContest = "0";

            // Never pick cycling / duathlon / XCM / MTB lists on mixed events (e.g. Vitosha 100 Day 1 Cyclists)
            boolean isNonRunningList = lower.contains("cyclist") || lower.contains("bike") || lower.contains("mtb")
                    || lower.contains("duathlon") || lower.contains("дуатлон") || lower.contains("xcm")
                    || lower.contains("xco") || lower.contains("вело") || lower.contains("колоезд");
            if (isNonRunningList) {
                continue;
            }

            boolean isSecondaryList = lower.contains("sprint") || lower.contains("team")
                    || lower.contains("отбор") || lower.contains("щафет") || lower.contains("relay")
                    || lower.contains("age group") || lower.contains("възрастов")
                    || lower.contains("winners list")
                    || lower.contains("details-ranks") || lower.contains("details by km");

            SelectedList candidate = new SelectedList(name, itemContest);
            if (anyVisible == null && !isSecondaryList) {
                anyVisible = candidate;
            }

            boolean matchesContest = "0".equals(contestId) || contestId.equals(itemContest) || "0".equals(itemContest);
            if (!matchesContest) {
                continue;
            }

            if (fallbackForContest == null) {
                fallbackForContest = candidate;
            }

            boolean isExplicitRunners = !isSecondaryList
                    && (showAs.contains("runner") || lower.contains("runners")
                    || lower.contains("скороход") || lower.contains("бяган"));
            if (isExplicitRunners) {
                runnerSpecific = candidate;
            }

            if (!isSecondaryList && ("results".equals(showAs) || showAs.startsWith("results ")
                    || lower.contains("gender results")
                    || lower.contains("live results") || lower.contains("overall")
                    || lower.contains("резулт") || lower.contains("класир"))) {
                bestForContest = candidate;
                if (contestId.equals(itemContest) && !"0".equals(contestId)) {
                    return bestForContest;
                }
            }
        }

        if (runnerSpecific != null) return runnerSpecific;
        if (bestForContest != null) return bestForContest;
        if (anyVisible != null) return anyVisible;
        if (fallbackForContest != null) return fallbackForContest;
        JsonNode first = lists.get(0);
        return new SelectedList(
                first.path("Name").asText("Result Lists|Overall"),
                first.path("Contest").asText("0").trim()
        );
    }

    public record SelectedList(String name, String contestParam) {
    }

    private record ListFetchBatch(String listName, String listContestParam, Set<String> requestedContests) {
    }

    /**
     * Parses RaceResult /results/list JSON payloads into normalized {@link ParsedResultRow} objects.
     * Supports flat arrays under "data" as well as nested gender/contest maps (e.g. {"#1_5 km":{"#1_Female":[[...]]}}).
     */
    public List<ParsedResultRow> parseResultListJson(String json) throws IOException {
        return parseResultListJson(json, Set.of(), Map.of());
    }

    /**
     * Parses RaceResult /results/list JSON while isolating only {@code requestedContestIds}
     * whenever the payload returns all contests grouped at the top level of {@code data}
     * (common on RaceResult lists configured with {@code Contest: "0"}, such as Balkan Cross Country
     * Championships and Race Timing BG multi-distance events).
     */
    public List<ParsedResultRow> parseResultListJson(
            String json,
            Set<String> requestedContestIds,
            Map<String, String> contestNamesById
    ) throws IOException {
        if (json == null || json.isBlank()) {
            throw new IllegalArgumentException("Empty JSON received from my.raceresult.com");
        }
        JsonNode root = objectMapper.readTree(json);
        JsonNode dataNode = root.has("data") ? root.get("data") : root;

        List<String> fieldHints = extractFieldHints(root);
        List<ParsedResultRow> rows = new ArrayList<>();
        Set<String> seenRunners = new HashSet<>();
        Set<String> seenBibs = new HashSet<>();

        boolean filterByContest = requestedContestIds != null && !requestedContestIds.isEmpty() && dataNode.isObject();
        Map<String, String> topLevelKeyToContestId = filterByContest
                ? matchTopLevelContestKeys(dataNode, contestNamesById)
                : Map.of();

        if (filterByContest && !topLevelKeyToContestId.isEmpty()) {
            Iterator<Map.Entry<String, JsonNode>> fields = dataNode.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                String key = entry.getKey();
                String matchedContestId = topLevelKeyToContestId.get(key);
                if (matchedContestId == null || !requestedContestIds.contains(matchedContestId)) {
                    continue; // Strictly skip other contests so distances never mix!
                }
                String cleanContestLabel = stripHashPrefix(key);
                collectRows(entry.getValue(), key, cleanContestLabel, fieldHints, rows, seenRunners, seenBibs);
            }
        } else {
            collectRows(dataNode, null, null, fieldHints, rows, seenRunners, seenBibs);
        }

        if (rows.isEmpty()) {
            throw new IllegalStateException("No finished runner rows found in my.raceresult.com payload.");
        }
        return rows;
    }

    /**
     * Maps top-level JSON keys in {@code data} (such as {@code "#1_Junior Women"} or {@code "#2_10 km"})
     * to their contest IDs from {@code config.contests}. Returns an empty map when the top-level keys
     * are NOT contest buckets (for example, gender buckets {@code "#1_Male"} / {@code "#2_Female"} on
     * a single-contest list whose contests are {@code "42 km"} / {@code "21 km"}).
     */
    private Map<String, String> matchTopLevelContestKeys(JsonNode dataNode, Map<String, String> contestNamesById) {
        if (contestNamesById == null || contestNamesById.isEmpty()) {
            return Map.of();
        }
        Map<String, String> normalizedNameToId = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : contestNamesById.entrySet()) {
            String norm = normalizeGroupLabel(e.getValue());
            if (!norm.isEmpty()) {
                normalizedNameToId.putIfAbsent(norm, e.getKey());
            }
        }

        Map<String, String> matched = new LinkedHashMap<>();
        int exactNameMatches = 0;
        Iterator<Map.Entry<String, JsonNode>> fields = dataNode.fields();
        while (fields.hasNext()) {
            String key = fields.next().getKey();
            Matcher m = HASH_KEY_PATTERN.matcher(key);
            String keyNum = m.matches() ? m.group(1) : null;
            String keyLabel = m.matches() ? m.group(2).trim() : key.trim();
            String normLabel = normalizeGroupLabel(keyLabel);

            String matchedId = null;
            if (keyNum != null && contestNamesById.containsKey(keyNum)) {
                String expectedNorm = normalizeGroupLabel(contestNamesById.get(keyNum));
                if (!expectedNorm.isEmpty() && (expectedNorm.equals(normLabel)
                        || normLabel.contains(expectedNorm)
                        || expectedNorm.contains(normLabel))) {
                    matchedId = keyNum;
                    exactNameMatches++;
                }
            }
            if (matchedId == null && normalizedNameToId.containsKey(normLabel)) {
                matchedId = normalizedNameToId.get(normLabel);
                exactNameMatches++;
            }
            if (matchedId == null) {
                for (Map.Entry<String, String> ce : contestNamesById.entrySet()) {
                    String cn = normalizeGroupLabel(ce.getValue());
                    if (cn.length() >= 3 && !GENERIC_NON_CONTEST_LABELS.contains(normLabel)
                            && (normLabel.contains(cn) || cn.contains(normLabel))) {
                        matchedId = ce.getKey();
                        exactNameMatches++;
                        break;
                    }
                }
            }
            if (matchedId != null) {
                matched.put(key, matchedId);
            }
        }

        return exactNameMatches > 0 ? matched : Map.of();
    }

    private String stripHashPrefix(String key) {
        if (key == null) return "";
        Matcher m = HASH_KEY_PATTERN.matcher(key.trim());
        return m.matches() ? m.group(2).trim() : key.trim();
    }

    private String normalizeGroupLabel(String raw) {
        if (raw == null) return "";
        return raw.toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{Nd}]+", " ")
                .trim();
    }

    private void collectRows(
            JsonNode node,
            String groupHint,
            String contestCategoryHint,
            List<String> fieldHints,
            List<ParsedResultRow> out,
            Set<String> seenRunners,
            Set<String> seenBibs
    ) {
        if (node == null || node.isNull()) return;

        if (node.isArray()) {
            if (!node.isEmpty() && node.get(0).isValueNode()) {
                ParsedResultRow parsed = parseArrayRow(
                        node, groupHint, contestCategoryHint, fieldHints, seenRunners, seenBibs
                );
                if (parsed != null) {
                    out.add(parsed);
                }
            } else {
                for (JsonNode child : node) {
                    collectRows(child, groupHint, contestCategoryHint, fieldHints, out, seenRunners, seenBibs);
                }
            }
        } else if (node.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                String key = entry.getKey();
                String lowerKey = stripHashPrefix(key).toLowerCase(Locale.ROOT);
                // Skip non-finisher sub-buckets (DNS / DNF / DSQ / incomplete laps)
                if (lowerKey.equals("dns") || lowerKey.equals("dnf") || lowerKey.equals("dsq")
                        || lowerKey.startsWith("lap") || lowerKey.contains("did not")) {
                    continue;
                }
                String combinedHint = (groupHint == null || groupHint.isBlank())
                        ? key
                        : (key == null || key.isBlank() ? groupHint : groupHint + " " + key);
                collectRows(entry.getValue(), combinedHint, contestCategoryHint, fieldHints, out, seenRunners, seenBibs);
            }
        }
    }

    private ParsedResultRow parseArrayRow(
            JsonNode rowNode,
            String groupHint,
            String contestCategoryHint,
            List<String> fieldHints,
            Set<String> seenRunners,
            Set<String> seenBibs
    ) {
        List<String> cells = new ArrayList<>(rowNode.size());
        for (JsonNode cell : rowNode) {
            cells.add(cleanCell(cell.asText("")));
        }
        if (cells.size() < 3) {
            return null;
        }

        // Reject explicit DNF / DNS / DSQ / OVT rows and incomplete-lap deficit rows ("-17 LAP")
        for (String cell : cells) {
            String upperCell = cell.trim().toUpperCase(Locale.ROOT);
            if (upperCell.equals("DNF") || upperCell.equals("DNS") || upperCell.equals("DSQ")
                    || upperCell.equals("DISQ") || upperCell.equals("DQ")
                    || upperCell.equals("OOT") || upperCell.equals("OVT") || upperCell.equals("NC")
                    || upperCell.equals("DID NOT FINISH") || upperCell.equals("DID NOT START")
                    || upperCell.equals("DISQUALIFIED")
                    || upperCell.equals("ДИСКВАЛИФИЦИРАН") || upperCell.equals("ДИСКВАЛИФИЦ.")
                    || upperCell.equals("НЕЗАВЪРШИЛ") || upperCell.equals("НЕСТАРТИРАЛ")
                    || upperCell.startsWith("DNF ") || upperCell.startsWith("DSQ ")
                    || upperCell.startsWith("DQ ") || upperCell.startsWith("DNS ")
                    || upperCell.startsWith("OVT ") || upperCell.startsWith("OOT ")
                    || upperCell.matches("^-\\d+\\s*LAPS?$")
                    || upperCell.matches("^-\\d+\\s*ОБИКОЛК.*$")) {
                return null;
            }
        }

        // Check rank / WithStatus(...) column if present: reject non-finisher status tokens or dashes
        int rankIdx = findRankHintIndex(fieldHints);
        Integer officialRank = null;
        if (rankIdx >= 0 && rankIdx < cells.size()) {
            String rankCell = cells.get(rankIdx).trim();
            String upperRank = rankCell.toUpperCase(Locale.ROOT);
            if (upperRank.equals("-") || upperRank.equals("--")
                    || upperRank.matches(".*\\b(DNF|DNS|DSQ|DISQ|DQ|OVT|OOT|NC)\\b.*")) {
                return null;
            }
            String digitsOnly = rankCell.replaceAll("\\.$", "").trim();
            if (DIGITS_ONLY.matcher(digitsOnly).matches()) {
                int parsedRank = Integer.parseInt(digitsOnly);
                if (parsedRank > 0) {
                    officialRank = parsedRank;
                }
            }
        }

        // 0. If the list exposes an explicit split/status column (e.g. LastSplitName_2 on Vitosha 100,
        //    or LastSplitNameFull on Tech Run 2026), skip runners who haven't reached Finish or stopped
        //    at an intermediate / Start-Finish lap checkpoint.
        int splitNameIdx = findHintIndex(fieldHints, "lastsplitname", "splitname");
        if (splitNameIdx >= 0 && splitNameIdx < cells.size()) {
            String splitStatus = cells.get(splitNameIdx).trim().toLowerCase(Locale.ROOT);
            if (splitStatus.isEmpty()
                    || splitStatus.contains("start") || splitStatus.contains("старт")
                    || splitStatus.contains("lap") || splitStatus.contains("обикол")
                    || splitStatus.contains("split")
                    || splitStatus.matches(".*\\d+\\s*(?:km|км)\\b.*")) {
                return null;
            }
            boolean isExplicitFinish = splitStatus.equals("finish")
                    || splitStatus.equals("finished")
                    || splitStatus.equals("финал")
                    || splitStatus.equals("финиширал")
                    || splitStatus.startsWith("finish ")
                    || splitStatus.startsWith("finished ")
                    || splitStatus.startsWith("финал ");
            if (!isExplicitFinish) {
                return null;
            }
        }

        // 1. Find finish time (prefer reliable chip/net time, guard against gun-vs-chip anomalies, never gap time)
        int chipIdx = findHintIndex(fieldHints, "finish.chip", "chiptime", "nettime", "started([");
        int gunIdx = findHintIndex(fieldHints, "finish.gun", "guntime", ".gun");
        RaceTime chipTime = (chipIdx >= 0 && chipIdx < cells.size()) ? tryParseTime(cells.get(chipIdx)) : null;
        RaceTime gunTime = (gunIdx >= 0 && gunIdx < cells.size()) ? tryParseTime(cells.get(gunIdx)) : null;

        int timeIdx = -1;
        RaceTime finishTime = null;
        if (chipTime != null || gunTime != null) {
            finishTime = ResultSanityValidator.selectReliableFinishTime(gunTime, chipTime, officialRank, null);
            timeIdx = (finishTime != null && finishTime.equals(chipTime) && chipIdx >= 0) ? chipIdx : gunIdx;
        }
        if (finishTime == null) {
            timeIdx = findHintIndex(fieldHints, "finishtime", "lastsplit_", "finish", "time", "време", "резултат");
            if (timeIdx >= 0 && timeIdx < cells.size()) {
                finishTime = tryParseTime(cells.get(timeIdx));
            }
        }
        if (finishTime == null) {
            for (int i = cells.size() - 1; i >= 0; i--) {
                String hint = i < fieldHints.size() ? fieldHints.get(i) : "";
                if (hint.contains("gap")) continue;
                RaceTime candidate = tryParseTime(cells.get(i));
                if (candidate != null) {
                    finishTime = candidate;
                    timeIdx = i;
                    break;
                }
            }
        }
        if (finishTime == null) {
            return null;
        }

        // 2. Find runner full name (explicitly skip NATION.IOCNAME / COUNTRY.IOCNAME columns!)
        String fullName = null;
        int nameIdx = findNameHintIndex(fieldHints);
        int firstIdx = findHintIndex(fieldHints, "firstname", "first name");
        int lastIdx = findHintIndex(fieldHints, "lastname", "last name");
        if (nameIdx >= 0 && nameIdx < cells.size() && looksLikeName(cells.get(nameIdx))) {
            fullName = cells.get(nameIdx);
        } else if (firstIdx >= 0 && lastIdx >= 0 && firstIdx < cells.size() && lastIdx < cells.size()) {
            fullName = (cells.get(firstIdx) + " " + cells.get(lastIdx)).trim();
        } else {
            for (int i = 0; i < cells.size(); i++) {
                if (i == timeIdx) continue;
                String cell = cells.get(i);
                if (looksLikeName(cell) && cell.contains(" ")) {
                    fullName = cell;
                    nameIdx = i;
                    break;
                }
            }
        }
        if (fullName == null || fullName.isBlank()) {
            return null;
        }

        // Normalize "PETROV, Ivan" -> "Ivan PETROV"
        if (fullName.contains(",")) {
            String[] split = fullName.split(",", 2);
            if (split.length == 2 && !split[0].isBlank() && !split[1].isBlank()) {
                fullName = split[1].trim() + " " + split[0].trim();
            }
        }

        String normalized = BulgarianTransliterator.normalizeName(fullName);
        if (normalized.isEmpty() || !seenRunners.add(normalized)) {
            return null;
        }

        // 3. Bib number
        String bib = null;
        int bibIdx = findHintIndex(fieldHints, "bib", "номер", "startno");
        if (bibIdx >= 0 && bibIdx < cells.size() && DIGITS_ONLY.matcher(cells.get(bibIdx)).matches()) {
            bib = cells.get(bibIdx);
        } else {
            for (int i = 0; i < Math.min(3, cells.size()); i++) {
                if (i == nameIdx || i == timeIdx) continue;
                if (DIGITS_ONLY.matcher(cells.get(i)).matches()) {
                    bib = cells.get(i);
                    break;
                }
            }
        }
        String safeBib = (bib != null && !bib.isEmpty() && seenBibs.add(bib)) ? bib : null;

        // 4. Gender, birth year, club, category
        Gender gender = Gender.OTHER;
        int genderIdx = findHintIndex(fieldHints, "sex", "gender", "пол");
        if (genderIdx >= 0 && genderIdx < cells.size()) {
            gender = inferGender(cells.get(genderIdx));
        }
        if (gender == Gender.OTHER) {
            for (int i = 0; i < cells.size(); i++) {
                if (i == nameIdx || i == timeIdx) continue;
                Gender g = inferStrictGenderToken(cells.get(i));
                if (g != Gender.OTHER) {
                    gender = g;
                    break;
                }
            }
        }
        if (gender == Gender.OTHER && groupHint != null) {
            gender = inferGender(groupHint);
        }

        Integer birthYear = null;
        int yobIdx = findHintIndex(fieldHints, "yob", "year", "birth", "година", "роден");
        if (yobIdx >= 0 && yobIdx < cells.size() && YEAR_PATTERN.matcher(cells.get(yobIdx)).matches()) {
            birthYear = Integer.parseInt(cells.get(yobIdx));
        } else if (fieldHints.isEmpty()) {
            // Only heuristically scan cells for a birth year when the payload provides no column headers,
            // skipping BIB / ID / name / time cells so bibs like #2026-#2029 are never mistaken for birth years.
            for (int i = 1; i < cells.size(); i++) {
                if (i == bibIdx || i == nameIdx || i == timeIdx) continue;
                if (YEAR_PATTERN.matcher(cells.get(i)).matches()) {
                    birthYear = Integer.parseInt(cells.get(i));
                    break;
                }
            }
        }

        String club = null;
        int clubIdx = findHintIndex(fieldHints, "club", "team", "клуб", "отбор");
        if (clubIdx >= 0 && clubIdx < cells.size()) {
            String candidate = cells.get(clubIdx);
            if (!candidate.isBlank() && !"-".equals(candidate) && !candidate.equalsIgnoreCase(fullName)) {
                club = candidate;
            }
        }

        String category = null;
        int catIdx = findHintIndex(fieldHints, "ag_rank_name", "agegroup", "category", "категория");
        if (catIdx >= 0 && catIdx < cells.size() && !cells.get(catIdx).isBlank()) {
            category = cells.get(catIdx);
        } else if (contestCategoryHint != null && !contestCategoryHint.isBlank()) {
            category = contestCategoryHint;
        } else {
            category = gender.getDbValue();
        }

        String nationality = null;
        int natIdx = findNationalityHintIndex(fieldHints);
        if (natIdx >= 0 && natIdx < cells.size()) {
            nationality = ResultSanityValidator.normalizeNationality(cells.get(natIdx));
        }

        return new ParsedResultRow(
                safeBib,
                fullName,
                gender,
                birthYear,
                club,
                category,
                ResultStatus.FINISHED,
                finishTime,
                null,
                null,
                nationality
        );
    }

    private List<String> extractFieldHints(JsonNode root) {
        List<String> hints = new ArrayList<>();
        JsonNode dataFields = root.path("DataFields");
        if (dataFields.isArray()) {
            for (JsonNode f : dataFields) {
                hints.add(f.asText("").toLowerCase(Locale.ROOT));
            }
            return hints;
        }
        JsonNode fields = root.path("list").path("Fields");
        if (fields.isArray()) {
            for (JsonNode f : fields) {
                hints.add(f.path("Expression").asText(f.path("Label").asText("")).toLowerCase(Locale.ROOT));
            }
        }
        return hints;
    }

    private int findNameHintIndex(List<String> hints) {
        String[] needles = {"flname", "displayname", "fullname", "lfname", "име", "състезател", "name"};
        for (String needle : needles) {
            for (int i = 0; i < hints.size(); i++) {
                String h = hints.get(i);
                if (h.contains("nation") || h.contains("country") || h.contains("ioc") || h.contains("club")
                        || h.contains("team") || h.contains("ag_")) {
                    continue;
                }
                if (h.contains(needle)) {
                    return i;
                }
            }
        }
        return -1;
    }

    private int findNationalityHintIndex(List<String> hints) {
        String[] needles = {"nation", "country", "ioc", "nationality"};
        for (String needle : needles) {
            for (int i = 0; i < hints.size(); i++) {
                if (hints.get(i).contains(needle)) {
                    return i;
                }
            }
        }
        for (int i = 0; i < hints.size(); i++) {
            String h = hints.get(i).trim();
            if (h.equals("nat") || h.startsWith("nat.") || h.endsWith(".nat")) {
                return i;
            }
        }
        return -1;
    }

    private int findRankHintIndex(List<String> hints) {
        String[] needles = {"withstatus(", "genderrank", "overallrank", "rank", "place", "pos", "място"};
        for (String needle : needles) {
            for (int i = 0; i < hints.size(); i++) {
                String h = hints.get(i);
                if (h.contains("gap") || h.contains("club") || h.contains("team") || h.contains("ag_") || h.contains("split")) {
                    continue;
                }
                if (h.contains(needle)) {
                    return i;
                }
            }
        }
        return -1;
    }

    private int findHintIndex(List<String> hints, String... needles) {
        for (String needle : needles) {
            for (int i = 0; i < hints.size(); i++) {
                if (hints.get(i).contains(needle)) {
                    return i;
                }
            }
        }
        return -1;
    }

    private RaceTime tryParseTime(String cell) {
        if (cell == null || !CLOCK_TIME_PATTERN.matcher(cell).matches()) {
            return null;
        }
        try {
            return RaceTime.parse(cell);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private boolean looksLikeName(String value) {
        if (value == null || value.length() < 4) return false;
        if (CLOCK_TIME_PATTERN.matcher(value).matches() || DIGITS_ONLY.matcher(value).matches()) return false;
        int letters = 0;
        for (char c : value.toCharArray()) {
            if (Character.isLetter(c)) letters++;
        }
        return letters >= 3;
    }

    private Gender inferStrictGenderToken(String raw) {
        if (raw == null) return Gender.OTHER;
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        if (lower.equals("m") || lower.equals("м") || lower.equals("male") || lower.equals("men") || lower.equals("мъже") || lower.equals("мъж")) {
            return Gender.M;
        }
        if (lower.equals("f") || lower.equals("w") || lower.equals("ж") || lower.equals("female") || lower.equals("women") || lower.equals("жени") || lower.equals("жена")) {
            return Gender.F;
        }
        return Gender.OTHER;
    }

    private Gender inferGender(String raw) {
        Gender strict = inferStrictGenderToken(raw);
        if (strict != Gender.OTHER) return strict;
        if (raw == null) return Gender.OTHER;
        String lower = raw.toLowerCase(Locale.ROOT);
        if (lower.contains("women") || lower.contains("female") || lower.contains("жени") || lower.contains("жена") || lower.contains("девойк")) {
            return Gender.F;
        }
        if (lower.contains("men") || lower.contains("male") || lower.contains("мъже") || lower.contains("мъж") || lower.contains("юнош")) {
            return Gender.M;
        }
        return Gender.OTHER;
    }

    private String cleanCell(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("<[^>]+>", " ")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private String extractFragmentParam(String fragment, String key) {
        if (fragment == null || fragment.isBlank()) return null;
        for (String part : fragment.split("&")) {
            String[] kv = part.split("=", 2);
            if (kv.length == 2 && kv[0].trim().equalsIgnoreCase(key)) {
                return kv[1].trim();
            }
        }
        return null;
    }

    private String httpGet(URI uri) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(18))
                .header("User-Agent", "RunHub-Sync/1.0 (+https://github.com/MNedkov09/runscore-bg)")
                .header("Accept", "application/json, text/plain, */*")
                .GET()
                .build();
        java.util.concurrent.CompletableFuture<HttpResponse<String>> future =
                httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        HttpResponse<String> response;
        try {
            response = future.get(25, java.util.concurrent.TimeUnit.SECONDS);
        } catch (java.util.concurrent.TimeoutException ex) {
            future.cancel(true);
            throw new IOException("Timed out reading response from " + uri.getHost(), ex);
        } catch (java.util.concurrent.ExecutionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof IOException io) throw io;
            throw new IOException("HTTP request failed for " + uri.getHost() + ": " + (cause != null ? cause.getMessage() : ex.getMessage()), cause);
        }
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("my.raceresult.com returned HTTP " + response.statusCode());
        }
        return response.body();
    }
}
