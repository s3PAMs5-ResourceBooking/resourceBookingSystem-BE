package pl.rbs.reservations.resource.infrastructure;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import pl.rbs.reservations.config.AppProperties;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.regex.Pattern;

/** Uzupełnia brakujące pliki zdjęć demo w magazynie po migracjach Flyway. */
@Component
@Profile("demo & !prod & !production")
public class DemoPhotoInitializer implements ApplicationRunner {
    private static final String UUID_PART = "[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}";
    private static final Pattern PATH = Pattern.compile(UUID_PART + "/" + UUID_PART + "\\.(?:png|webp|jpe?g)");
    private final DataSource dataSource;
    private final Path root;

    public DemoPhotoInitializer(DataSource dataSource, AppProperties properties) {
        this.dataSource = dataSource;
        this.root = Path.of(properties.storage().uploadDir()).toAbsolutePath().normalize();
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement("SELECT storage_path, size_bytes FROM resource_photo");
             var rows = statement.executeQuery()) {
            while (rows.next()) {
                String relative = rows.getString(1);
                if (!PATH.matcher(relative).matches()) continue;
                var source = new ClassPathResource("demo/photos/" + relative);
                if (source.exists()) copyIfMissing(source, root.resolve(relative), rows.getLong(2));
            }
        }
    }

    private static void copyIfMissing(ClassPathResource source, Path target, long expectedSize)
            throws IOException {
        if (Files.exists(target)) return;
        Path folder = Files.createDirectories(target.getParent());
        if (Files.isSymbolicLink(folder)) throw new IOException("Symlink in demo uploads: " + folder);
        Path temp = Files.createTempFile(folder, ".demo-", ".tmp");
        try {
            try (InputStream input = source.getInputStream()) {
                if (Files.copy(input, temp, StandardCopyOption.REPLACE_EXISTING) != expectedSize) {
                    throw new IOException("Niepoprawny rozmiar pliku demo: " + source.getPath());
                }
            }
            try {
                Files.move(temp, target);
            } catch (FileAlreadyExistsException ignored) {
                // Inna instancja zdążyła zapisać ten plik.
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
