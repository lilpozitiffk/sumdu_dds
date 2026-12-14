package ua.sumdu.traveler.service;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import ua.sumdu.traveler.api.dto.CreatePhotoRequest;
import ua.sumdu.traveler.error.NotFoundException;
import ua.sumdu.traveler.error.StateConflictException;
import ua.sumdu.traveler.error.ValidationException;
import ua.sumdu.traveler.model.Photo;
import ua.sumdu.traveler.model.PhotoUpload;
import ua.sumdu.traveler.repository.LocationRepository;
import ua.sumdu.traveler.repository.PhotoRepository;
import ua.sumdu.traveler.sharding.ShardExecutor;
import ua.sumdu.traveler.sharding.ShardIds;
import ua.sumdu.traveler.storage.PhotoStorage;

@Service
public class PhotoService {

    private static final Logger log = LoggerFactory.getLogger(PhotoService.class);

    private static final Map<String, String> EXTENSIONS = Map.of(
            "image/jpeg", "jpg",
            "image/png", "png",
            "image/webp", "webp");

    private final PhotoRepository photos;
    private final LocationRepository locations;
    private final PhotoStorage storage;
    private final ShardExecutor shards;
    private final long maxSize;
    private final Duration uploadTtl;
    private final Duration downloadTtl;
    private final Duration pendingTtl;

    public PhotoService(PhotoRepository photos, LocationRepository locations, PhotoStorage storage, ShardExecutor shards,
                        @Value("${photos.max-size-bytes}") long maxSize,
                        @Value("${photos.upload-url-ttl}") Duration uploadTtl,
                        @Value("${photos.download-url-ttl}") Duration downloadTtl,
                        @Value("${photos.pending-ttl}") Duration pendingTtl) {
        this.photos = photos;
        this.locations = locations;
        this.storage = storage;
        this.shards = shards;
        this.maxSize = maxSize;
        this.uploadTtl = uploadTtl;
        this.downloadTtl = downloadTtl;
        this.pendingTtl = pendingTtl;
    }

    public PhotoUpload requestUpload(UUID locationId, CreatePhotoRequest r) {
        String extension = EXTENSIONS.get(r.getContentType());
        if (extension == null) {
            throw new ValidationException("content_type must be one of image/jpeg, image/png, image/webp");
        }
        if (r.getSizeBytes() > maxSize) {
            throw new ValidationException("size_bytes must be at most " + maxSize);
        }
        Photo photo = shards.inTransaction(locationId, () -> {
            UUID planId = locations.findPlanId(locationId)
                    .orElseThrow(() -> new NotFoundException("Location not found"));
            UUID id = ShardIds.newLocationId(locationId);
            String key = "plans/" + planId + "/locations/" + locationId + "/" + id + "." + extension;
            return photos.insertPending(id, locationId, key, r.getContentType(), r.getSizeBytes());
        });
        String url = storage.presignUpload(photo.objectKey(), photo.contentType(), photo.sizeBytes(), uploadTtl);
        return new PhotoUpload(photo.id(), url, "PUT",
                Map.of("Content-Type", photo.contentType()),
                OffsetDateTime.now(ZoneOffset.UTC).plus(uploadTtl),
                "/api/photos/" + photo.id() + "/confirm");
    }

    public Photo confirm(UUID photoId) {
        return shards.inTransaction(photoId, () -> {
            Photo photo = photos.findForUpdate(photoId).orElseThrow(() -> new NotFoundException("Photo not found"));
            if ("uploaded".equals(photo.status())) {
                return withUrl(photo);
            }
            HeadObjectResponse head = storage.head(photo.objectKey())
                    .orElseThrow(() -> new StateConflictException("photo file has not been uploaded yet"));
            if (head.contentLength() != photo.sizeBytes() || !photo.contentType().equals(head.contentType())
                    || !looksLike(photo.contentType(), storage.firstBytes(photo.objectKey(), 12))) {
                storage.deleteQuietly(List.of(photo.objectKey()));
                throw new ValidationException("Uploaded file does not match the declared image type or size");
            }
            return withUrl(photos.markUploaded(photoId));
        });
    }

    public Photo get(UUID photoId) {
        Photo photo = shards.inShard(photoId, () -> photos.findById(photoId))
                .orElseThrow(() -> new NotFoundException("Photo not found"));
        return "uploaded".equals(photo.status()) ? withUrl(photo) : photo;
    }

    public List<Photo> listForLocation(UUID locationId) {
        List<Photo> list = shards.inReadOnlyTransaction(locationId, () -> {
            if (locations.findPlanId(locationId).isEmpty()) {
                throw new NotFoundException("Location not found");
            }
            return photos.findUploadedByLocation(locationId);
        });
        return list.stream().map(this::withUrl).toList();
    }

    public void delete(UUID photoId) {
        String key = shards.inShard(photoId, () -> photos.deleteReturningKey(photoId))
                .orElseThrow(() -> new NotFoundException("Photo not found"));
        storage.deleteQuietly(List.of(key));
    }

    @Scheduled(fixedDelayString = "${photos.cleanup-interval}", initialDelayString = "${photos.cleanup-interval}")
    public void cleanupPending() {
        OffsetDateTime before = OffsetDateTime.now(ZoneOffset.UTC).minus(pendingTtl);
        int total = shards.onAllShards(key -> {
            List<Photo> stale = shards.inTransactionOnKey(key, () -> {
                List<Photo> rows = photos.lockStalePending(before, 500);
                photos.deleteByIds(rows.stream().map(Photo::id).toList());
                return rows;
            });
            storage.deleteQuietly(stale.stream().map(Photo::objectKey).toList());
            return stale.size();
        }).values().stream().mapToInt(Integer::intValue).sum();
        if (total > 0) {
            log.info("Removed {} unconfirmed photo upload(s)", total);
        }
    }

    private Photo withUrl(Photo photo) {
        return photo.withDownloadUrl(storage.presignDownload(photo.objectKey(), downloadTtl));
    }

    private static boolean looksLike(String contentType, byte[] b) {
        return switch (contentType) {
            case "image/jpeg" -> b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF;
            case "image/png" -> b.length >= 4 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G';
            case "image/webp" -> b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                    && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
            default -> false;
        };
    }
}
