package ua.sumdu.traveler.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public class CreatePhotoRequest {

    @NotBlank(message = "content_type is required")
    private String contentType;

    @NotNull(message = "size_bytes is required")
    @Positive(message = "size_bytes must be positive")
    private Long sizeBytes;

    public String getContentType() {
        return contentType;
    }

    public void setContentType(String contentType) {
        this.contentType = contentType;
    }

    public Long getSizeBytes() {
        return sizeBytes;
    }

    public void setSizeBytes(Long sizeBytes) {
        this.sizeBytes = sizeBytes;
    }
}
