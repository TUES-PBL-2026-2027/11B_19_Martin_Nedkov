package bg.runscore.domain.sync;

import bg.runscore.domain.importer.ParsedResultRow;

import java.util.List;

public record SyncPayload(
        List<ParsedResultRow> finalResults,
        List<ParsedSplitUpdate> liveSplits,
        String summaryMessage
) {
    public int totalRecords() {
        return finalResults.size() + liveSplits.size();
    }
}
