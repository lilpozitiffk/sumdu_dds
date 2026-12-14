package ua.sumdu.traveler.model;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;

public record Photo(
        UUID id,
        UUID locationId,
        @JsonIgnore String objectKey,
        String contentType,
        long sizeBytes,
        String status,
        OffsetDateTime createdAt,
        OffsetDateTime uploadedAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) String downloadUrl) {

    public Photo withDownloadUrl(String url) {
        return new Photo(id, locationId, objectKey, contentType, sizeBytes, status, createdAt, uploadedAt, url);
    }
}
