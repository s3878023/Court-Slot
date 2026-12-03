package com.courtslot.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.Locale;
import java.util.UUID;

@Service
public class ImageStorageService {
    private static final long MAX_IMAGE_BYTES = 20 * 1024 * 1024;
    private static final long MAX_IMAGE_PIXELS = 25_000_000;

    private final Path uploadDirectory;

    public ImageStorageService(@Value("${app.uploads.directory:./data/uploads}") String uploadDirectory) {
        this.uploadDirectory = Path.of(uploadDirectory).toAbsolutePath().normalize();
    }

    public String store(MultipartFile image) {
        if (image == null || image.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose an image to upload.");
        }
        if (image.getSize() > MAX_IMAGE_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Images must be 20 MB or smaller.");
        }
        try {
            byte[] data = image.getBytes();
            String extension = validatedExtension(data);
            Files.createDirectories(uploadDirectory);
            String fileName = UUID.randomUUID() + extension;
            Files.write(uploadDirectory.resolve(fileName), data);
            return "/media/" + fileName;
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (IOException exception) {
            throw new IllegalStateException("Could not save the uploaded image.", exception);
        }
    }

    public void delete(String imageUrl) {
        if (imageUrl == null || !imageUrl.startsWith("/media/")) {
            return;
        }
        String fileName = imageUrl.substring("/media/".length());
        if (!fileName.matches("[0-9a-fA-F-]{36}\\.(png|jpe?g)")) {
            return;
        }
        try {
            Files.deleteIfExists(uploadDirectory.resolve(fileName).normalize());
        } catch (IOException exception) {
            throw new IllegalStateException("Could not delete the previous image.", exception);
        }
    }

    private String validatedExtension(byte[] data) throws IOException {
        try (ImageInputStream input = ImageIO.createImageInputStream(new java.io.ByteArrayInputStream(data))) {
            if (input == null) {
                throw invalidImage();
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw invalidImage();
            }
            ImageReader reader = readers.next();
            try {
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                String extension;
                if (format.equals("png")) {
                    extension = ".png";
                } else if (format.equals("jpeg") || format.equals("jpg")) {
                    extension = ".jpg";
                } else {
                    throw invalidImage();
                }
                reader.setInput(input, true, true);
                try {
                    long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                    if (pixels <= 0 || pixels > MAX_IMAGE_PIXELS) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                                "Image dimensions must not exceed 25 megapixels.");
                    }
                    BufferedImage decoded = reader.read(0);
                    if (decoded == null) {
                        throw invalidImage();
                    }
                    decoded.flush();
                    return extension;
                } catch (IOException exception) {
                    throw invalidImage();
                }
            } finally {
                reader.dispose();
            }
        }
    }

    private ResponseStatusException invalidImage() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Upload a valid PNG or JPEG image.");
    }
}
