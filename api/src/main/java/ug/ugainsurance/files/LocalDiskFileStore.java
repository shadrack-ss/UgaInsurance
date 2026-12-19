package ug.ugainsurance.files;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Files on local disk under {@code ugainsurance.files.dir}, for development and the demo. */
@Component
class LocalDiskFileStore implements FileStore {

    private final Path root;

    LocalDiskFileStore(@Value("${ugainsurance.files.dir:}") String dir) throws IOException {
        if (dir == null || dir.isBlank()) {
            throw new IllegalStateException("Set ugainsurance.files.dir (FILES_DIR) to a folder for uploaded files");
        }
        this.root = Path.of(dir).toAbsolutePath().normalize();
        Files.createDirectories(root);
    }

    @Override
    public void put(String key, byte[] bytes) throws IOException {
        Path file = resolve(key);
        Files.createDirectories(file.getParent());
        Files.write(file, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
    }

    @Override
    public byte[] get(String key) throws IOException {
        return Files.readAllBytes(resolve(key));
    }

    private Path resolve(String key) {
        Path file = root.resolve(key).normalize();
        if (!file.startsWith(root)) {
            throw new IllegalArgumentException("Bad storage key");
        }
        return file;
    }
}
