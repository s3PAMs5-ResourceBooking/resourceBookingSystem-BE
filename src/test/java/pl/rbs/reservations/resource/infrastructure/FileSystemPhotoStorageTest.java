package pl.rbs.reservations.resource.infrastructure;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import pl.rbs.reservations.common.ApiException;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FileSystemPhotoStorageTest {

    @TempDir
    Path root;

    @Test
    void storesReadsAndDeletesFile() {
        FileSystemPhotoStorage storage = new FileSystemPhotoStorage(root);
        UUID resourceId = UUID.randomUUID();

        String path = storage.store(resourceId, "png", new ByteArrayInputStream(new byte[]{1, 2, 3}));

        assertThat(path).startsWith(resourceId + "/").endsWith(".png");
        assertThat(storage.read(path)).containsExactly(1, 2, 3);
        storage.delete(path);
        assertThat(Files.exists(root.resolve(path))).isFalse();
    }

    @Test
    void missingFileIsNotFound() {
        FileSystemPhotoStorage storage = new FileSystemPhotoStorage(root);

        assertThatThrownBy(() -> storage.read("nope.png"))
                .isInstanceOf(ApiException.class)
                .extracting("code").isEqualTo("PHOTO_NOT_FOUND");
    }

    @Test
    void pathTraversalIsBlocked() {
        FileSystemPhotoStorage storage = new FileSystemPhotoStorage(root);

        assertThatThrownBy(() -> storage.resolve("../../etc/passwd")).isInstanceOf(IllegalArgumentException.class);
    }
}
