package pl.rbs.reservations.resource.infrastructure;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import pl.rbs.reservations.common.ApiException;
import pl.rbs.reservations.common.ErrorCodes;
import pl.rbs.reservations.config.AppProperties;
import pl.rbs.reservations.resource.application.PhotoStorage;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

/**
 * Zdjęcia na dysku w katalogu {@code app.storage.upload-dir} (w Dockerze — wolumen).
 */
@Slf4j
@Component
public class FileSystemPhotoStorage implements PhotoStorage {

    private final Path root;

    @Autowired
    public FileSystemPhotoStorage(AppProperties properties) {
        this(Path.of(properties.storage().uploadDir()));
    }

    FileSystemPhotoStorage(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    @Override
    public String store(UUID resourceId, String extension, InputStream content) {
        String relative = resourceId + "/" + UUID.randomUUID() + "." + extension;
        Path target = resolve(relative);
        try {
            Files.createDirectories(target.getParent());
            Files.copy(content, target, StandardCopyOption.REPLACE_EXISTING);
            return relative;
        } catch (IOException ex) {
            throw new UncheckedIOException("Nie udało się zapisać zdjęcia", ex);
        }
    }

    @Override
    public byte[] read(String storagePath) {
        try {
            return Files.readAllBytes(resolve(storagePath));
        } catch (IOException ex) {
            throw ApiException.notFound(ErrorCodes.PHOTO_NOT_FOUND, "Plik zdjęcia nie istnieje.");
        }
    }

    @Override
    public void delete(String storagePath) {
        try {
            Files.deleteIfExists(resolve(storagePath));
        } catch (IOException ex) {
            log.warn("Nie udało się usunąć pliku {}", storagePath, ex);
        }
    }

    /** Chroni przed wyjściem poza katalog magazynu (np. {@code ../../etc/passwd}). */
    Path resolve(String relative) {
        Path path = root.resolve(relative).normalize();
        if (!path.startsWith(root)) {
            throw new IllegalArgumentException("Niedozwolona ścieżka pliku: " + relative);
        }
        return path;
    }
}
