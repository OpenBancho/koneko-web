package com.osuserverlist.koneko.routes;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.osuserverlist.koneko.auth.UserSession;

import io.javalin.config.JavalinConfig;
import io.javalin.http.Context;

/**
 * The backups page of the staff panel.
 *
 * <p>The work is done by {@code backup-files.sh} of bjar-docker, in a container of its own. This leaves one request in a folder
 * both can see and shows the status the script writes there. Passwords only go that way, never back. Whoever can change where the
 * backups go can send everything the server knows there, so this is for developers only.</p>
 */
public final class BackupRoutes {

    private static final Logger logger = LoggerFactory.getLogger("Backups");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final Path FOLDER = Path.of("data", "backup");
    /** The script touches its status every minute. */
    private static final Duration SILENT = Duration.ofMinutes(3);

    private static final Set<String> ACTIONS = Set.of("save", "run", "check");
    private static final Set<String> SWITCHES = Set.of("enabled", "here", "replays", "maps", "pictures", "website", "env", "extra");
    private static final Map<String, int[]> NUMBERS = Map.of("port", new int[] { 1, 65535 }, "at", new int[] { 0, 23 },
            "dumps", new int[] { 1, 1000 }, "daily", new int[] { 1, 1000 }, "weekly", new int[] { 0, 1000 },
            "monthly", new int[] { 0, 1000 }, "limit", new int[] { 0, 10_000_000 });
    private static final List<Integer> EVERY = List.of(1, 2, 3, 4, 6, 8, 12, 24);

    /** What a text may look like when it is not empty, and what to say when it does not. */
    private record Text(Pattern pattern, String problem) {
        static Text of(String pattern, String problem) {
            return new Text(Pattern.compile(pattern), problem);
        }
    }

    private static final Map<String, Text> TEXTS = Map.ofEntries(
            Map.entry("kind", Text.of("s3|sftp|rest", "There is no such kind of storage.")),
            Map.entry("endpoint", Text.of("https?://[A-Za-z0-9.:_-]{1,253}/?", "The address of the storage looks like https://s3.example.com.")),
            Map.entry("bucket", Text.of("[A-Za-z0-9][A-Za-z0-9._-]{1,62}", "The bucket can have letters, numbers, dots and dashes.")),
            Map.entry("region", Text.of("[A-Za-z0-9-]{1,50}", "The region looks like eu-central-1.")),
            Map.entry("key", Text.of("[\\x21-\\x7e]{1,300}", "The key ID cannot have spaces.")),
            Map.entry("host", Text.of("[A-Za-z0-9][A-Za-z0-9.-]{0,252}", "Enter the server without sftp:// and without a user, like backup.example.com.")),
            Map.entry("user", Text.of("[A-Za-z0-9_][A-Za-z0-9._-]{0,99}", "The user can have letters, numbers, dots and dashes.")),
            Map.entry("url", Text.of("https?://[A-Za-z0-9.:_/-]{1,300}", "The address of the REST server looks like https://backup.example.com.")),
            Map.entry("login", Text.of("[\\x21-\\x39\\x3b-\\x7e]{1,300}", "The user cannot have spaces or colons.")),
            Map.entry("path", Text.of("(?!.*\\.\\.)/?[A-Za-z0-9._-][A-Za-z0-9._/-]{0,199}", "The folder can have letters, numbers, dots and dashes.")),
            Map.entry("secret", Text.of("[\\x20-\\x7e]{1,500}", "The secret key has characters that cannot be right.")),
            Map.entry("password", Text.of("[\\x20-\\x7e]{12,500}", "The password needs at least 12 characters, without accents or line breaks.")));

    /** What is missing before backups can go there. */
    private static final Map<String, List<String>> NEEDED = Map.of("s3", List.of("endpoint", "bucket", "key"),
            "sftp", List.of("host", "user", "path"), "rest", List.of("url"));

    private BackupRoutes() {
    }

    public static void register(JavalinConfig config) {
        config.routes.get("/admin/api/backups", BackupRoutes::read);
        config.routes.post("/admin/api/backups", BackupRoutes::ask);
    }

    private static UserSession developer(Context ctx) {
        UserSession session = AdminRoutes.requireStaff(ctx);
        if (session != null && !AdminRoutes.mayManagePlugins(session)) {
            ctx.status(403).json(Map.of("status", "Backups can only be managed by a developer."));
            return null;
        }
        return session;
    }

    private static void read(Context ctx) {
        if (developer(ctx) != null) {
            ctx.header("Cache-Control", "private, no-store");
            ctx.json(status(FOLDER, Instant.now()));
        }
    }

    private static void ask(Context ctx) throws IOException {
        UserSession session = developer(ctx);
        if (session == null) {
            return;
        }
        if (!AccountRoutes.sameOrigin(ctx)) {
            ctx.status(403).json(Map.of("status", "Cross-site requests are not allowed."));
            return;
        }
        try {
            JsonNode body = MAPPER.readTree(ctx.body());
            String action = body.path("action").asText();
            if (!ACTIONS.contains(action)) {
                throw new IllegalArgumentException("There is no such action.");
            }
            ObjectNode request = MAPPER.createObjectNode().put("action", action);
            if (action.equals("save")) {
                request.set("settings", checked(body.path("settings")));
            }

            synchronized (BackupRoutes.class) {
                JsonNode now = status(FOLDER, Instant.now());
                if (!now.path("running").asBoolean()) {
                    ctx.status(503).json(Map.of("status", "The backup service is not running."));
                    return;
                }
                if (!now.path("state").asText().equals("idle") || Files.exists(FOLDER.resolve("request.json"))) {
                    ctx.status(409).json(Map.of("status", "The backup service is busy. Try again when it is done."));
                    return;
                }
                byte[] random = new byte[8];
                ThreadLocalRandom.current().nextBytes(random);
                String id = HexFormat.of().formatHex(random);
                leave(FOLDER, request.put("id", id));
                // Never the settings: there are passwords in them.
                logger.info("Staff <{}>({}) asked the backup service to <{}>{}", session.getUsername(), session.getUserId(), action,
                        action.equals("save") ? ", other place: " + place(request.path("settings")) : "");
                ctx.status(202).json(Map.of("id", id));
            }
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            ctx.status(400).json(Map.of("status", "The request is not valid JSON."));
        } catch (IllegalArgumentException e) {
            ctx.status(400).json(Map.of("status", e.getMessage()));
        }
    }

    /** Where the backups go now, for the log. */
    private static String place(JsonNode settings) {
        if (!settings.path("enabled").asBoolean()) {
            return "off";
        }
        return settings.path("kind").asText() + " " + settings.path(switch (settings.path("kind").asText()) {
            case "s3" -> "endpoint";
            case "sftp" -> "host";
            default -> "url";
        }).asText();
    }

    /** What the script says about itself, with {@code running: false} when it has been silent for too long. */
    static ObjectNode status(Path folder, Instant now) {
        Path file = folder.resolve("status.json");
        try {
            if (MAPPER.readTree(file.toFile()) instanceof ObjectNode status) {
                return status.put("running", Files.getLastModifiedTime(file).toInstant().isAfter(now.minus(SILENT)));
            }
        } catch (IOException e) {
            // Not there yet, or the setup has no such service.
        }
        return MAPPER.createObjectNode().put("running", false);
    }

    /** Readable for nobody else, and complete before it gets the name the script looks for. */
    static void leave(Path folder, ObjectNode request) throws IOException {
        Path temporary = Files.createTempFile(folder, ".request", ".tmp");
        if (Files.getFileStore(temporary).supportsFileAttributeView("posix")) {
            Files.setPosixFilePermissions(temporary, PosixFilePermissions.fromString("rw-------"));
        }
        Files.write(temporary, MAPPER.writeValueAsBytes(request));
        Files.move(temporary, folder.resolve("request.json"), StandardCopyOption.REPLACE_EXISTING);
    }

    /** @return the settings that were sent, without anything unknown; the script checks them again */
    static ObjectNode checked(JsonNode sent) {
        ObjectNode settings = MAPPER.createObjectNode();
        for (String name : SWITCHES) {
            settings.put(name, sent.path(name).asBoolean());
        }
        NUMBERS.forEach((name, range) -> {
            JsonNode number = sent.path(name);
            if (!number.isIntegralNumber() || !number.canConvertToInt() || number.intValue() < range[0] || number.intValue() > range[1]) {
                throw new IllegalArgumentException("A number is missing or outside of what is possible: "
                        + name + " can be " + range[0] + " to " + range[1] + ".");
            }
            settings.put(name, number.intValue());
        });
        if (!EVERY.contains(sent.path("every").asInt())) {
            throw new IllegalArgumentException("Choose how often a backup is made.");
        }
        settings.put("every", sent.path("every").asInt());

        boolean enabled = settings.path("enabled").asBoolean();
        String kind = sent.path("kind").asText();
        TEXTS.forEach((name, text) -> {
            String value = name.equals("secret") || name.equals("password") ? sent.path(name).asText() : sent.path(name).asText().strip();
            if (!value.isEmpty() && !text.pattern().matcher(value).matches()) {
                throw new IllegalArgumentException(text.problem());
            }
            settings.put(name, value);
        });
        if (kind.isBlank() || enabled && NEEDED.get(kind).stream().anyMatch(name -> settings.path(name).asText().isEmpty())) {
            throw new IllegalArgumentException("Something is missing to reach the other place.");
        }
        return settings;
    }
}
