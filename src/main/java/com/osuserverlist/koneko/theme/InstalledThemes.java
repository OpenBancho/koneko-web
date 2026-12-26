package com.osuserverlist.koneko.theme;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * The folder with the installed themes: {@code <id>.json} for each, and its picture next to it as {@code <id>.png}.
 *
 * <p>The marketplace fills it, and an operator can put a theme of their own there by hand.</p>
 */
public final class InstalledThemes {

    /** An id is a file name here, and the marketplace's rule for ids is narrower. */
    private static final String ID = "[A-Za-z0-9][A-Za-z0-9_-]{0,60}";
    private static final List<String> IMAGE_TYPES = List.of("webp", "png", "jpg");
    private static final int MAX_BYTES = 2 * 1024 * 1024;

    private static final Logger logger = LoggerFactory.getLogger("InstalledThemes");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final Path folder;

    public InstalledThemes(Path folder) {
        this.folder = folder;
    }

    /** Sorted by file name. A file that is not a theme is skipped, so one broken theme does not hide the others. */
    public List<Map<String, Object>> list() throws IOException {
        if (!Files.isDirectory(folder)) {
            return List.of();
        }

        List<Path> files;
        try (Stream<Path> all = Files.list(folder)) {
            files = all.filter(file -> file.getFileName().toString().endsWith(".json")).sorted().toList();
        }

        List<Map<String, Object>> themes = new ArrayList<>();
        for (Path file : files) {
            try {
                if (Files.size(file) > MAX_BYTES) {
                    throw new IOException("larger than 2 MB");
                }
                Map<String, Object> theme = MAPPER.readValue(file.toFile(), new TypeReference<>() {});
                String id = String.valueOf(theme.get("id"));
                if (!id.matches(ID) || !file.getFileName().toString().equals(id + ".json")) {
                    throw new IOException("the file must be named after the theme's id");
                }
                themes.add(theme);
            } catch (IOException e) {
                logger.warn("Skipped the theme {}: {}", file, e.getMessage());
            }
        }
        return themes;
    }

    /** @return the theme, or null when it is not installed */
    public Map<String, Object> get(String id) throws IOException {
        return list().stream().filter(theme -> theme.get("id").equals(id)).findFirst().orElse(null);
    }

    /** @return the theme's picture, or null when it has none */
    public Path image(String id) {
        if (!id.matches(ID)) {
            return null;
        }
        return IMAGE_TYPES.stream().map(type -> folder.resolve(id + "." + type)).filter(Files::isRegularFile).findFirst().orElse(null);
    }

    /**
     * Installs a theme or replaces the installed version.
     *
     * @param image     its picture, or null
     * @param imageType webp, png or jpg
     */
    public void save(Map<String, Object> theme, byte[] image, String imageType) throws IOException {
        String id = String.valueOf(theme.get("id"));
        if (!id.matches(ID)) {
            throw new IllegalArgumentException("The theme has an invalid id.");
        }
        if (image != null && !IMAGE_TYPES.contains(imageType)) {
            throw new IllegalArgumentException("The theme has a picture of an unknown type.");
        }

        Files.createDirectories(folder);
        deleteImages(id);
        if (image != null) {
            Files.write(folder.resolve(id + "." + imageType), image);
        }

        // Written next to it first, so a full disk cannot leave half a theme behind.
        Path temporary = folder.resolve(id + ".tmp");
        Files.write(temporary, MAPPER.writerWithDefaultPrettyPrinter().writeValueAsBytes(theme));
        Files.move(temporary, folder.resolve(id + ".json"), StandardCopyOption.REPLACE_EXISTING);
    }

    public void remove(String id) throws IOException {
        if (get(id) == null) {
            throw new IllegalArgumentException("This theme is not installed.");
        }
        Files.delete(folder.resolve(id + ".json"));
        deleteImages(id);
    }

    private void deleteImages(String id) throws IOException {
        for (String type : IMAGE_TYPES) {
            Files.deleteIfExists(folder.resolve(id + "." + type));
        }
    }
}
