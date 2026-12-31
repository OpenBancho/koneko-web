package com.osuserverlist.koneko.plugin;

import com.osuserverlist.shared.plugin.PluginFolder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * The parts of the plugins folder only koneko-web touches: it alone writes {@code state.json},
 * and it alone reads what the other servers report about themselves.
 */
public final class PluginState {

    private static final Logger logger = LoggerFactory.getLogger("Plugins");

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private PluginState() {
    }

    public static void write(Path folder, PluginFolder.State state) throws IOException {
        // Sorted, so the file reads the same way however the sets were built.
        PluginFolder.writeAtomically(folder.resolve("state.json"), MAPPER.writeValueAsBytes(Map.of(
                "disabled", new TreeSet<>(state.disabled()),
                "removed", new TreeSet<>(state.removed()))));
    }

    /**
     * Deletes the jars that were marked as removed. One that another server still has open stays
     * on the list, so nobody loads it again, and is tried once more at the next start.
     */
    static PluginFolder.State deleteRemoved(Path folder, PluginFolder.State state) {
        Set<String> locked = new TreeSet<>();

        for (String name : state.removed()) {
            // The file is hand-editable: only a plain jar name inside the folder is ever deleted.
            if (!name.matches("[0-9A-Za-z][0-9A-Za-z._-]*\\.jar")) {
                logger.warn("state.json lists <{}> as removed, which is not the name of a plugin jar", name);
                continue;
            }

            try {
                Files.deleteIfExists(folder.resolve(name));
            } catch (IOException e) {
                locked.add(name);
            }
        }

        PluginFolder.State left = new PluginFolder.State(state.disabled(), locked);

        if (!left.removed().equals(state.removed())) {
            try {
                write(folder, left);
            } catch (IOException e) {
                logger.warn("Could not update state.json in <{}>: {}", folder, e.toString());
            }
        }

        return left;
    }

    /** What a server last reported, or null when it never did: {@code startedAt} and {@code plugins}. */
    public static Map<String, PluginFolder.Status> readStatus(Path folder, String server) {
        Path file = folder.resolve("status").resolve(server + ".json");

        if (!Files.isRegularFile(file)) {
            return null;
        }

        try {
            JsonNode plugins = MAPPER.readTree(file.toFile()).path("plugins");
            Map<String, PluginFolder.Status> status = new LinkedHashMap<>();

            plugins.properties().forEach(entry -> status.put(entry.getKey(), new PluginFolder.Status(
                    entry.getValue().path("version").asText(), entry.getValue().path("state").asText())));

            return status;
        } catch (IOException e) {
            logger.warn("Could not read what <{}> reports about its plugins: {}", server, e.toString());
            return null;
        }
    }
}
