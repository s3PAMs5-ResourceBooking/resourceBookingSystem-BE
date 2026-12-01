package pl.rbs.reservations.resource.application;

import java.io.InputStream;
import java.util.UUID;

/**
 * Magazyn plików zdjęć zasobów. Ścieżka zwracana przez {@link #store} jest zapisywana w bazie.
 */
public interface PhotoStorage {

    String store(UUID resourceId, String extension, InputStream content);

    byte[] read(String storagePath);

    void delete(String storagePath);
}
