package ua.sumdu.traveler.model;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

public record PhotoUpload(
        UUID photoId,
        String uploadUrl,
        String method,
        Map<String, String> headers,
        OffsetDateTime expiresAt,
        String confirmUrl) {
}
