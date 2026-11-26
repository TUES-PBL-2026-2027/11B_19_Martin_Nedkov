package bg.runscore.domain.sync;

import bg.runscore.domain.importer.ParsedResultRow;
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
 * URL (with optional #contest={id}&list={name} fragment).
 */
@Component
public class RaceResultFeedProvider implements TimingFeedProvider {

    private static final Pattern EVENT_ID_PATTERN = Pattern.compile("/(\\d{4,8})(?:/|$)");
    private static final Pattern CLOCK_TIME_PATTERN = Pattern.compile("^\\d{1,2}:\\d{2}(?::\\d{2})?(?:[.,]\\d{1,3})?$");
    private static final Pattern YEAR_PATTERN = Pattern.compile("^(19[3-9]\\d|20[0-2]\\d)$");
    private static final Pattern DIGITS_ONLY = Pattern.compile("^\\d{1,6}$");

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
            String dataJson;
            String lowerPath = uri.getPath() == null ? "" : uri.getPath().toLowerCase(Locale.ROOT);
            if (lowerPath.contains("/results/list") || lowerPath.contains("/rrpublish/data/list")) {
                dataJson = httpGet(uri);
            } else {
                dataJson = fetchFromEventPage(uri);
            }

            List<ParsedResultRow> rows = parseResultListJson(dataJson);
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

    private String fetchFromEventPage(URI eventUri) throws IOException, InterruptedException {
        Matcher idMatcher = EVENT_ID_PATTERN.matcher(eventUri.getPath() == null ? "" : eventUri.getPath());
        if (!idMatcher.find()) {
            throw new IllegalArgumentException("Could not find numeric RaceResult event ID in URL: " + eventUri);
        }
        String eventId = idMatcher.group(1);
        String fragment = eventUri.getFragment() == null ? "" : eventUri.getFragment();
        String requestedContest = extractFragmentParam(fragment, "contest");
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

        String contestParam = (requestedContest != null && !requestedContest.isBlank()) ? requestedContest : "0";
        String listName = (requestedList != null && !requestedList.isBlank())
                ? requestedList
                : pickBestResultListName(config, contestParam);

        String encodedList = URLEncoder.encode(listName, StandardCharsets.UTF_8);
        String encodedKey = URLEncoder.encode(key, StandardCharsets.UTF_8);
        URI listUri = URI.create(
                baseUrl + "/" + eventId
                        + "/results/list?key=" + encodedKey
                        + "&listname=" + encodedList
                        + "&page=results&contest=" + URLEncoder.encode(contestParam, StandardCharsets.UTF_8)
                        + "&r=all&l=0"
        );
        return httpGet(listUri);
    }

    private String pickBestResultListName(JsonNode config, String contestId) {
        JsonNode lists = config.path("Tab").path("Config").path("Lists");
        if (!lists.isArray()) {
            lists = config.path("lists");
        }
        if (!lists.isArray() || lists.isEmpty()) {
            return "Result Lists|Overall";
        }

        String bestForContest = null;
        String fallbackForContest = null;
        String anyVisible = null;

        for (JsonNode item : lists) {
            String name = item.path("Name").asText(item.path("name").asText("")).trim();
            if (name.isEmpty()) continue;
            String mode = item.path("Mode").asText("").trim().toLowerCase(Locale.ROOT);
            String format = item.path("Format").asText("V");
            if ("hidden".equals(mode) || (!format.isEmpty() && !format.contains("V"))) {
                continue;
            }
            String lower = (name + " " + item.path("ShowAs").asText("")).toLowerCase(Locale.ROOT);
            String showAs = item.path("ShowAs").asText("").trim().toLowerCase(Locale.ROOT);
            boolean isSecondaryList = lower.contains("sprint") || lower.contains("team")
                    || lower.contains("отбор") || lower.contains("щафет") || lower.contains("relay")
                    || lower.contains("age group") || lower.contains("възрастов")
                    || lower.contains("details-ranks") || lower.contains("details by km");

            if (anyVisible == null && !isSecondaryList) {
                anyVisible = name;
            }

            String itemContest = item.path("Contest").asText("0").trim();
            boolean matchesContest = "0".equals(contestId) || contestId.equals(itemContest) || "0".equals(itemContest);
            if (!matchesContest) {
                continue;
            }

            if (fallbackForContest == null) {
                fallbackForContest = name;
            }
            if (!isSecondaryList && ("results".equals(showAs) || lower.contains("gender results")
                    || lower.contains("live results") || lower.contains("overall")
                    || lower.contains("резулт") || lower.contains("класир"))) {
                bestForContest = name;
                if (contestId.equals(itemContest)) {
                    return bestForContest;
                }
            }
        }

        if (bestForContest != null) return bestForContest;
        if (anyVisible != null) return anyVisible;
        if (fallbackForContest != null) return fallbackForContest;
        return lists.get(0).path("Name").asText("Result Lists|Overall");
    }

    /**
     * Parses RaceResult /results/list JSON payloads into normalized {@link ParsedResultRow} objects.
     * Supports flat arrays under "data" as well as nested gender/contest maps (e.g. {"#1_5 km":{"#1_Female":[[...]]}}).
     */
    public List<ParsedResultRow> parseResultListJson(String json) throws IOException {
        if (json == null || json.isBlank()) {
            throw new IllegalArgumentException("Empty JSON received from my.raceresult.com");
        }
        JsonNode root = objectMapper.readTree(json);
        JsonNode dataNode = root.has("data") ? root.get("data") : root;

        List<String> fieldHints = extractFieldHints(root);
        List<ParsedResultRow> rows = new ArrayList<>();
        Set<String> seenRunners = new HashSet<>();
        Set<String> seenBibs = new HashSet<>();

        collectRows(dataNode, null, fieldHints, rows, seenRunners, seenBibs);

        if (rows.isEmpty()) {
            throw new IllegalStateException("No finished runner rows found in my.raceresult.com payload.");
        }
        return rows;
    }

    private void collectRows(
            JsonNode node,
            String groupHint,
            List<String> fieldHints,
            List<ParsedResultRow> out,
            Set<String> seenRunners,
            Set<String> seenBibs
    ) {
        if (node == null || node.isNull()) return;

        if (node.isArray()) {
            if (!node.isEmpty() && node.get(0).isValueNode()) {
                ParsedResultRow parsed = parseArrayRow(node, groupHint, fieldHints, seenRunners, seenBibs);
                if (parsed != null) {
                    out.add(parsed);
                }
            } else {
                for (JsonNode child : node) {
                    collectRows(child, groupHint, fieldHints, out, seenRunners, seenBibs);
                }
            }
        } else if (node.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                String key = entry.getKey();
                String combinedHint = (groupHint == null || groupHint.isBlank())
                        ? key
                        : (key == null || key.isBlank() ? groupHint : groupHint + " " + key);
                collectRows(entry.getValue(), combinedHint, fieldHints, out, seenRunners, seenBibs);
            }
        }
    }

    private ParsedResultRow parseArrayRow(
            JsonNode rowNode,
            String groupHint,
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

        // 1. Find finish time (prefer chip/net time like Finish.CHIP or Started([{LastSplit}]), then gun/finish time, never gap time)
        int timeIdx = findHintIndex(fieldHints, "finish.chip", "chiptime", "nettime", "started([", "finishtime", "finish.gun", ".gun", "finish", "time", "време", "резултат");
        RaceTime finishTime = null;
        if (timeIdx >= 0 && timeIdx < cells.size()) {
            finishTime = tryParseTime(cells.get(timeIdx));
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

        // 2. Find runner full name (explicitly skip NATION.IOCNAME / country columns!)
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
        } else {
            for (String cell : cells) {
                if (YEAR_PATTERN.matcher(cell).matches()) {
                    birthYear = Integer.parseInt(cell);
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
        } else {
            category = gender.getDbValue();
        }

        return new ParsedResultRow(
                safeBib,
                fullName,
                gender,
                birthYear,
                club,
                category,
                ResultStatus.FINISHED,
                finishTime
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
                if (h.contains("nation") || h.contains("ioc") || h.contains("club") || h.contains("team") || h.contains("ag_")) {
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
        if (lower.contains("women") || lower.contains("female") || lower.contains("жени") || lower.contains("жена")) {
            return Gender.F;
        }
        if (lower.contains("men") || lower.contains("male") || lower.contains("мъже") || lower.contains("мъж")) {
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
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("my.raceresult.com returned HTTP " + response.statusCode());
        }
        return response.body();
    }
}
