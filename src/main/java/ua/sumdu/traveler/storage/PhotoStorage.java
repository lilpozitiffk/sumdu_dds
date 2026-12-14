package ua.sumdu.traveler.storage;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.Delete;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.ObjectIdentifier;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Component
public class PhotoStorage implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PhotoStorage.class);

    private final S3Client s3;
    private final S3Presigner presigner;
    private final String bucket;

    public PhotoStorage(S3Client s3, S3Presigner presigner, @Value("${storage.bucket}") String bucket) {
        this.s3 = s3;
        this.presigner = presigner;
        this.bucket = bucket;
    }

    @Override
    public void run(ApplicationArguments args) throws InterruptedException {
        for (int attempt = 1; ; attempt++) {
            try {
                s3.headBucket(b -> b.bucket(bucket));
                return;
            } catch (NoSuchBucketException e) {
                s3.createBucket(b -> b.bucket(bucket));
                log.info("Created bucket {}", bucket);
                return;
            } catch (SdkException e) {
                if (attempt >= 10) {
                    log.warn("Photo storage is not reachable, photos will not work until it is: {}", e.getMessage());
                    return;
                }
                Thread.sleep(2000);
            }
        }
    }

    public String presignUpload(String key, String contentType, long size, Duration ttl) {
        return presigner.presignPutObject(p -> p
                        .signatureDuration(ttl)
                        .putObjectRequest(o -> o.bucket(bucket).key(key).contentType(contentType).contentLength(size)))
                .url().toString();
    }

    public String presignDownload(String key, Duration ttl) {
        return presigner.presignGetObject(p -> p
                        .signatureDuration(ttl)
                        .getObjectRequest(o -> o.bucket(bucket).key(key)))
                .url().toString();
    }

    public Optional<HeadObjectResponse> head(String key) {
        try {
            return Optional.of(s3.headObject(h -> h.bucket(bucket).key(key)));
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return Optional.empty();
            }
            throw e;
        }
    }

    public byte[] firstBytes(String key, int count) {
        return s3.getObjectAsBytes(g -> g.bucket(bucket).key(key).range("bytes=0-" + (count - 1))).asByteArray();
    }

    public boolean isAvailable() {
        try {
            s3.headBucket(b -> b.bucket(bucket));
            return true;
        } catch (SdkException e) {
            return false;
        }
    }

    public void deleteQuietly(Collection<String> keys) {
        if (keys.isEmpty()) {
            return;
        }
        List<ObjectIdentifier> ids = keys.stream().map(k -> ObjectIdentifier.builder().key(k).build()).toList();
        try {
            for (int i = 0; i < ids.size(); i += 1000) {
                List<ObjectIdentifier> part = ids.subList(i, Math.min(i + 1000, ids.size()));
                s3.deleteObjects(d -> d.bucket(bucket).delete(Delete.builder().objects(part).quiet(true).build()));
            }
        } catch (SdkException e) {
            log.warn("Could not delete {} photo object(s) from storage: {}", keys.size(), e.getMessage());
        }
    }
}
