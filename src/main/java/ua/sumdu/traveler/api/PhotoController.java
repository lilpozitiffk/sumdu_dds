package ua.sumdu.traveler.api;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import ua.sumdu.traveler.api.dto.CreatePhotoRequest;
import ua.sumdu.traveler.model.Photo;
import ua.sumdu.traveler.model.PhotoUpload;
import ua.sumdu.traveler.service.PhotoService;

@RestController
public class PhotoController {

    private final PhotoService photos;

    public PhotoController(PhotoService photos) {
        this.photos = photos;
    }

    @PostMapping("/api/locations/{locationId}/photos")
    @ResponseStatus(HttpStatus.CREATED)
    public PhotoUpload requestUpload(@PathVariable UUID locationId, @Valid @RequestBody CreatePhotoRequest request) {
        return photos.requestUpload(locationId, request);
    }

    @GetMapping("/api/locations/{locationId}/photos")
    public List<Photo> list(@PathVariable UUID locationId) {
        return photos.listForLocation(locationId);
    }

    @PostMapping("/api/photos/{id}/confirm")
    public Photo confirm(@PathVariable UUID id) {
        return photos.confirm(id);
    }

    @GetMapping("/api/photos/{id}")
    public Photo get(@PathVariable UUID id) {
        return photos.get(id);
    }

    @DeleteMapping("/api/photos/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        photos.delete(id);
    }
}
