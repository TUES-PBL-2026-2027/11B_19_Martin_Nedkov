package bg.runscore.controller;

import bg.runscore.domain.auth.JwtTokenService;
import bg.runscore.dto.ImportCsvRequest;
import bg.runscore.dto.ImportCsvResponse;
import bg.runscore.dto.LiveStandingDto;
import bg.runscore.dto.RecordSplitRequest;
import bg.runscore.service.TimingService;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/timing")
public class TimingController {

    private final TimingService timingService;
    private final JwtTokenService jwtTokenService;

    public TimingController(TimingService timingService, JwtTokenService jwtTokenService) {
        this.timingService = timingService;
        this.jwtTokenService = jwtTokenService;
    }

    @PostMapping("/races/{slug}/import-csv")
    public ImportCsvResponse importCsv(
            @PathVariable String slug,
            @Valid @RequestBody ImportCsvRequest request,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        jwtTokenService.requireOrganizerOrAdmin(authorizationHeader);
        return timingService.importCsvResults(slug, request);
    }

    @PostMapping(value = "/races/{slug}/import-pdf", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportCsvResponse importPdf(
            @PathVariable String slug,
            @RequestParam UUID raceDistanceId,
            @RequestParam("file") MultipartFile file,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) throws IOException {
        jwtTokenService.requireOrganizerOrAdmin(authorizationHeader);
        return timingService.importPdfResults(slug, raceDistanceId, file.getBytes());
    }

    @PostMapping("/races/{slug}/splits")
    public List<LiveStandingDto> recordSplit(
            @PathVariable String slug,
            @Valid @RequestBody RecordSplitRequest request,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        jwtTokenService.requireOrganizerOrAdmin(authorizationHeader);
        return timingService.recordLiveSplit(slug, request);
    }
}
