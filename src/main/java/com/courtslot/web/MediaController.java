package com.courtslot.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.net.MalformedURLException;
import java.nio.file.Path;
@RestController
public class MediaController {
    private final Path uploadDirectory;

    public MediaController(@Value("${app.uploads.directory:./data/uploads}") String uploadDirectory) {
        this.uploadDirectory = Path.of(uploadDirectory).toAbsolutePath().normalize();
    }

    @GetMapping("/media/{fileName:.+}")
    public ResponseEntity<Resource> image(@PathVariable("fileName") String fileName) {
        if (!fileName.matches("[0-9a-fA-F-]{36}\\.(png|jpe?g)")) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        Path imagePath = uploadDirectory.resolve(fileName).normalize();
        if (!imagePath.startsWith(uploadDirectory)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        try {
            Resource resource = new UrlResource(imagePath.toUri());
            if (!resource.exists() || !resource.isReadable()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            MediaType contentType = fileName.endsWith(".png") ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG;
            return ResponseEntity.ok().contentType(contentType)
                    .cacheControl(CacheControl.noCache()).body(resource);
        } catch (MalformedURLException exception) {
            throw new IllegalStateException("Could not read the uploaded image.", exception);
        }
    }
}
