package bg.runscore.dto;

public record SyncProviderDto(
        String providerKey,
        String displayName,
        String description,
        boolean requiresSourceUrl
) {
}
