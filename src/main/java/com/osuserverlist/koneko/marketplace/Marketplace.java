package com.osuserverlist.koneko.marketplace;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.jar.JarInputStream;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.osuserverlist.shared.plugin.PluginFolder;
import com.osuserverlist.koneko.plugin.PluginState;
import com.osuserverlist.koneko.theme.InstalledThemes;

/**
 * Installs plugins and themes from the OpenBancho marketplace into the plugins folder the three servers share.
 *
 * <p>Nothing here starts a plugin: the servers read the folder when they start. What this class refuses with an
 * {@link IllegalArgumentException} is written for the staff member who asked; an {@link IOException} means the marketplace or
 * the disk let us down.</p>
 */
public final class Marketplace {

    /** Reads a file of the marketplace. Tests replace it. */
    public interface Fetcher {
        /** @throws NotFound when the server says there is no such file */
        byte[] get(URI uri, int maxBytes) throws IOException;
    }

    public static final class NotFound extends IOException {
        private static final long serialVersionUID = 1L;
    }

    /** Something is wrong with the marketplace itself. The message is written for the staff member. */
    public static final class Problem extends IOException {
        private static final long serialVersionUID = 1L;

        Problem(String message) {
            super(message);
        }
    }

    private static final Logger logger = LoggerFactory.getLogger("Marketplace");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final List<String> SERVERS = List.of("koneko", "bancho", "lazer");

    private static final int MAX_INDEX_BYTES = 1024 * 1024;
    private static final int MAX_THEMES_BYTES = 2 * 1024 * 1024;
    private static final int MAX_IMAGE_BYTES = 2 * 1024 * 1024;
    private static final int MAX_JAR_BYTES = 32 * 1024 * 1024;
    private static final long CACHE_NANOS = Duration.ofMinutes(5).toNanos();

    /** A plugin of a catalogue together with the address of that catalogue. */
    private record Offer(Catalogue.Entry entry, URI base) {
    }

    /** @param images its pictures, the main one first */
    private record ThemeOffer(Map<String, Object> theme, List<String> images) {
    }

    /**
     * A theme with its main picture, ready to be installed.
     *
     * @param image     null when the theme has no picture
     * @param imageType the ending of the picture's name
     */
    public record ThemeDownload(Map<String, Object> theme, byte[] image, String imageType) {
    }

    /** What both catalogues said. The errors are for the page; what could be read stays usable next to them. */
    private record Offers(Map<String, Offer> plugins, Map<String, ThemeOffer> themes, Downloads downloads, String error, String keyError) {
    }

    /** How often everything was downloaded, by id. Only a hint for sorting: this file is not signed. */
    private record Downloads(Map<String, Long> plugins, Map<String, Long> themes) {
    }

    private record Installed(String id, String version, Path jar) {
    }

    private final Path folder;
    private final Path settings;
    private final InstalledThemes installedThemes;
    private final URI base;
    private final PublicKey publicKey;
    private final Fetcher fetcher;

    private Offers cached;
    private long cachedAt;

    /**
     * @param folder   the plugins folder
     * @param settings where the server's access key is kept
     * @param themes   the installed themes
     * @param url      the address of the marketplace, or empty to turn downloads off
     */
    public Marketplace(Path folder, Path settings, InstalledThemes themes, String url, String publicKeyBase64, Fetcher fetcher) {
        this.folder = folder;
        this.settings = settings;
        this.installedThemes = themes;
        this.fetcher = fetcher;
        this.base = url.isBlank() ? null : address(url);
        this.publicKey = base == null ? null : parseKey(publicKeyBase64);
    }

    private static URI address(String url) {
        URI uri = URI.create(url.endsWith("/") ? url : url + "/");
        boolean local = List.of("localhost", "127.0.0.1").contains(uri.getHost());
        if (uri.getHost() == null || !("https".equals(uri.getScheme()) || local && "http".equals(uri.getScheme()))) {
            throw new IllegalArgumentException("MARKETPLACE_URL must be an https address");
        }
        return uri;
    }

    private static PublicKey parseKey(String base64) {
        try {
            return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(base64)));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalArgumentException("MARKETPLACE_PUBLIC_KEY is not an Ed25519 public key", e);
        }
    }

    /** The real {@link Fetcher}. Redirects are not followed, so the address in the settings is the only one ever asked. */
    public static Fetcher http() {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();

        return (uri, maxBytes) -> {
            HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(60)).build();
            try {
                HttpResponse<byte[]> response = client.send(request,
                        HttpResponse.BodyHandlers.limiting(HttpResponse.BodyHandlers.ofByteArray(), maxBytes));
                if (response.statusCode() == 404) {
                    throw new NotFound();
                }
                if (response.statusCode() != 200) {
                    // Without the address: it may contain the access key.
                    throw new Problem("The marketplace answered with status " + response.statusCode() + ".");
                }
                return response.body();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted", e);
            }
        };
    }

    /** Everything the page shows. Never contains the access key, only whether there is one. */
    public synchronized Map<String, Object> view(boolean refresh) throws IOException {
        if (refresh) {
            cached = null;
        }

        Offers offers = offers();
        Map<String, Installed> installed = installed();
        Set<String> disabled = PluginFolder.readState(folder).disabled();

        Map<String, Map<String, PluginFolder.Status>> status = new LinkedHashMap<>();
        SERVERS.forEach(server -> status.put(server, PluginState.readStatus(folder, server)));

        Set<String> ids = new TreeSet<>(installed.keySet());
        ids.addAll(offers.plugins().keySet());

        List<Map<String, Object>> plugins = new ArrayList<>();
        for (String id : ids) {
            Offer offer = offers.plugins().get(id);
            Installed local = installed.get(id);

            Map<String, Object> plugin = new LinkedHashMap<>();
            plugin.put("id", id);
            plugin.put("installed", local == null ? null : local.version());
            plugin.put("enabled", !disabled.contains(id));
            plugin.put("servers", serverStates(id, local, disabled.contains(id), offer, status));

            if (offer != null) {
                Catalogue.Entry entry = offer.entry();
                plugin.put("name", entry.name());
                plugin.put("version", entry.version());
                plugin.put("author", entry.author());
                plugin.put("description", entry.description());
                plugin.put("details", entry.details());
                plugin.put("images", addresses(entry.images()));
                plugin.put("free", entry.free());
                plugin.put("compatible", entry.api() <= PluginFolder.API);
                // Closed plugins are not counted.
                plugin.put("downloads", offer.base() == base ? count(offers.downloads(), Downloads::plugins, id) : null);
                plugin.put("source", entry.source() == null ? null : offer.base().resolve(entry.source()).toString());
                plugin.put("runsOn", entry.servers());
                plugin.put("size", entry.size());
                plugin.put("sha256", entry.sha256());
            }
            plugins.add(plugin);
        }

        Map<String, Map<String, Object>> localThemes = new TreeMap<>();
        installedThemes.list().forEach(theme -> localThemes.put((String) theme.get("id"), theme));
        Set<String> themeIds = new TreeSet<>(localThemes.keySet());
        themeIds.addAll(offers.themes().keySet());

        List<Map<String, Object>> themes = new ArrayList<>();
        for (String id : themeIds) {
            ThemeOffer offer = offers.themes().get(id);
            Map<String, Object> local = localThemes.get(id);
            Map<String, Object> theme = offer == null ? local : offer.theme();

            Map<String, Object> summary = new LinkedHashMap<>();
            for (String key : List.of("id", "name", "description", "details", "author", "accent_color", "css_variables")) {
                summary.put(key, theme.get(key));
            }
            summary.put("version", offer == null ? null : theme.get("version"));
            summary.put("downloads", offer == null ? null : count(offers.downloads(), Downloads::themes, id));
            summary.put("installed", local == null ? null : String.valueOf(local.getOrDefault("version", "")));
            summary.put("images", offer != null ? addresses(offer.images())
                    : installedThemes.image(id) == null ? List.of() : List.of("/admin/api/themes/image/" + id));
            themes.add(summary);
        }

        Map<String, Object> view = new LinkedHashMap<>();
        view.put("available", base != null);
        view.put("error", offers.error());
        view.put("keyError", offers.keyError());
        view.put("hasKey", !accessKey().isEmpty());
        view.put("plugins", plugins);
        view.put("themes", themes);
        return view;
    }

    /** @return null when the marketplace has no numbers */
    private static Long count(Downloads downloads, Function<Downloads, Map<String, Long>> kind, String id) {
        return downloads == null ? null : kind.apply(downloads).getOrDefault(id, 0L);
    }

    /** Pictures go through this website: the address of a closed plugin's picture contains the access key. */
    private static List<String> addresses(List<String> images) {
        return images.stream().map(image -> "/admin/api/marketplace/image/" + image).toList();
    }

    /** What each server does with a plugin: running, failed, off, restart needed or not reporting. */
    private static Map<String, String> serverStates(String id, Installed local, boolean disabled, Offer offer,
            Map<String, Map<String, PluginFolder.Status>> status) {
        Map<String, String> states = new LinkedHashMap<>();

        status.forEach((server, plugins) -> {
            PluginFolder.Status reported = plugins == null ? null : plugins.get(id);
            boolean active = reported != null && reported.state().equals("started");

            if (reported != null && reported.state().equals("other-server")
                    || offer != null && !offer.entry().servers().contains(server)) {
                return;
            }

            if (local == null) {
                if (active) {
                    states.put(server, "restart needed");
                }
            } else if (plugins == null) {
                states.put(server, "not reporting");
            } else if (disabled) {
                states.put(server, active ? "restart needed" : "off");
            } else if (reported == null || !reported.version().equals(local.version())) {
                states.put(server, "restart needed");
            } else {
                states.put(server, switch (reported.state()) {
                    case "started" -> "running";
                    case "failed" -> "failed";
                    default -> "restart needed";
                });
            }
        });

        return states;
    }

    public synchronized void install(String id) throws IOException {
        Offer offer = offers().plugins().get(id);
        if (offer == null) {
            throw new IllegalArgumentException("The marketplace does not offer this plugin to this server.");
        }

        Catalogue.Entry entry = offer.entry();
        if (entry.api() > PluginFolder.API) {
            throw new IllegalArgumentException("This plugin needs a newer version of the servers.");
        }

        byte[] jar = fetcher.get(offer.base().resolve(entry.file()), MAX_JAR_BYTES);
        if (jar.length != entry.size() || !sha256(jar).equals(entry.sha256())) {
            throw new Problem("The download does not match the catalogue. Nothing was installed.");
        }
        requireIdentity(jar, entry);

        boolean update = installed().containsKey(id);
        Path target = folder.resolve(id + "-" + entry.version() + ".jar");
        // The same file may still be here, open in a running server, after a removal that has not been followed by a restart.
        if (!Files.exists(target) || !sha256(Files.readAllBytes(target)).equals(entry.sha256())) {
            Files.createDirectories(folder);
            Path temporary = Files.createTempFile(folder, id, ".tmp");
            try {
                Files.write(temporary, jar);
                // createTempFile makes the file private, but the other servers may run as other users.
                if (temporary.getFileSystem().supportedFileAttributeViews().contains("posix")) {
                    Files.setPosixFilePermissions(temporary, PosixFilePermissions.fromString("rw-r--r--"));
                }
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            } catch (FileSystemException e) {
                if (Files.exists(target)) {
                    throw new IllegalArgumentException("Restart the servers first: they still use an older file of this version.");
                }
                throw e;
            } finally {
                Files.deleteIfExists(temporary);
            }
        }

        PluginFolder.State state = PluginFolder.readState(folder);
        Set<String> removed = new HashSet<>(state.removed());
        removed.addAll(jars(id));
        removed.remove(target.getFileName().toString());
        Set<String> disabled = new HashSet<>(state.disabled());
        if (!update) {
            disabled.remove(id);
        }
        PluginState.write(folder, new PluginFolder.State(disabled, removed));
    }

    /** The plugin's own data stays, so installing it again continues where it left off. */
    public synchronized void remove(String id) throws IOException {
        requireInstalled(id);

        PluginFolder.State state = PluginFolder.readState(folder);
        Set<String> removed = new HashSet<>(state.removed());
        removed.addAll(jars(id));
        Set<String> disabled = new HashSet<>(state.disabled());
        disabled.remove(id);
        PluginState.write(folder, new PluginFolder.State(disabled, removed));
    }

    public synchronized void setEnabled(String id, boolean enabled) throws IOException {
        requireInstalled(id);

        PluginFolder.State state = PluginFolder.readState(folder);
        Set<String> disabled = new HashSet<>(state.disabled());
        if (enabled) {
            disabled.remove(id);
        } else {
            disabled.add(id);
        }
        PluginState.write(folder, new PluginFolder.State(disabled, state.removed()));
    }

    /** @return the theme, for {@code ThemeService} to check and install */
    public ThemeDownload theme(String id) throws IOException {
        ThemeOffer offer;
        synchronized (this) {
            offer = offers().themes().get(id);
        }
        if (offer == null) {
            throw new IllegalArgumentException("The marketplace does not have this theme.");
        }
        try {
            // The content is already here. This request is what the marketplace counts.
            fetcher.get(base.resolve("themes/" + id + ".json"), MAX_THEMES_BYTES);
        } catch (IOException e) {
            logger.debug("The download of theme <{}> was not counted", id);
        }
        if (offer.images().isEmpty()) {
            return new ThemeDownload(offer.theme(), null, null);
        }

        String image = offer.images().getFirst();
        return new ThemeDownload(offer.theme(), image(image), image.substring(image.indexOf('.') + 1));
    }

    /**
     * Downloads a picture of the catalogue.
     *
     * @throws NotFound when nothing in the catalogue has this picture
     */
    public byte[] image(String name) throws IOException {
        URI address = null;
        // Not held during the download: a page asks for all its pictures at once.
        synchronized (this) {
            Offers offers = offers();
            for (Offer offer : offers.plugins().values()) {
                if (offer.entry().images().contains(name)) {
                    address = offer.base().resolve("images/" + name);
                }
            }
            if (offers.themes().values().stream().anyMatch(theme -> theme.images().contains(name))) {
                address = base.resolve("images/" + name);
            }
        }
        if (address == null) {
            throw new NotFound();
        }

        byte[] image = fetcher.get(address, MAX_IMAGE_BYTES);
        if (!name.startsWith(sha256(image) + ".")) {
            throw new Problem("A picture does not match the catalogue.");
        }
        return image;
    }

    /** Stores the key that opens this server's closed plugins. An empty one forgets the current key. */
    public synchronized void setAccessKey(String key) throws IOException {
        if (key.isEmpty()) {
            Files.deleteIfExists(settings);
            cached = null;
            return;
        }

        // The key becomes part of an address, so its shape is checked before anything else.
        if (!key.matches("[0-9A-Za-z_-]{43}")) {
            throw new IllegalArgumentException("That is not a marketplace key.");
        }
        if (base == null) {
            throw new IllegalArgumentException("The marketplace is turned off on this server.");
        }
        try {
            fetch(privateBase(key));
        } catch (NotFound e) {
            throw new IllegalArgumentException("The marketplace does not know this key.");
        }

        Files.createDirectories(settings.toAbsolutePath().getParent());
        Files.write(settings, MAPPER.writeValueAsBytes(Map.of("key", key)));
        if (settings.toAbsolutePath().getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(settings, PosixFilePermissions.fromString("rw-------"));
        }
        cached = null;
    }

    private String accessKey() throws IOException {
        return Files.exists(settings) ? MAPPER.readTree(settings.toFile()).path("key").asText("") : "";
    }

    private URI privateBase(String key) {
        return base.resolve("private/" + key + "/");
    }

    private Catalogue fetch(URI from) throws IOException {
        byte[] index = fetcher.get(from.resolve("index.json"), MAX_INDEX_BYTES);
        String signature = new String(fetcher.get(from.resolve("index.json.sig"), 1024), StandardCharsets.US_ASCII);
        // shortcut: an old catalogue with a valid signature is accepted, refuse older ones if a release ever has to be recalled
        return Catalogue.verify(index, signature, publicKey);
    }

    private Offers offers() throws IOException {
        if (cached != null && System.nanoTime() - cachedAt < CACHE_NANOS) {
            return cached;
        }

        Map<String, Offer> plugins = new TreeMap<>();
        Map<String, ThemeOffer> themes = new TreeMap<>();
        Downloads downloads = null;
        String error = null;
        String keyError = null;

        if (base != null) {
            try {
                Catalogue catalogue = fetch(base);
                catalogue.plugins().forEach(entry -> plugins.put(entry.id(), new Offer(entry, base)));

                if (catalogue.themesSha256() != null) {
                    byte[] json = fetcher.get(base.resolve("themes.json"), MAX_THEMES_BYTES);
                    if (!sha256(json).equals(catalogue.themesSha256())) {
                        throw new Problem("The themes do not match the catalogue, so they are not used.");
                    }
                    for (JsonNode theme : MAPPER.readTree(json)) {
                        List<String> images = Catalogue.images(theme);
                        Map<String, Object> content = MAPPER.convertValue(theme, new TypeReference<>() { });
                        content.remove("images");
                        themes.put(theme.path("id").asText(), new ThemeOffer(content, images));
                    }
                }
            } catch (IOException e) {
                error = problem("The marketplace cannot be reached right now.", e);
            }
            if (error == null) {
                downloads = downloads();
            }

            String key = accessKey();
            // An edited settings file must not turn into some other address.
            if (key.matches("[0-9A-Za-z_-]{43}")) {
                try {
                    URI from = privateBase(key);
                    fetch(from).plugins().forEach(entry -> plugins.put(entry.id(), new Offer(entry, from)));
                } catch (NotFound e) {
                    keyError = "This key is not valid any more. Plugins that are already installed keep working.";
                } catch (IOException e) {
                    keyError = problem("The plugins for your key cannot be loaded right now.", e);
                }
            }
        }

        cached = new Offers(plugins, themes, downloads, error, keyError);
        cachedAt = System.nanoTime();
        return cached;
    }

    /** @return null when there are none, which must not get in the way of anything */
    private Downloads downloads() {
        try {
            JsonNode json = MAPPER.readTree(fetcher.get(base.resolve("downloads.json"), MAX_INDEX_BYTES));
            return new Downloads(counts(json.path("plugins")), counts(json.path("themes")));
        } catch (IOException e) {
            logger.debug("The marketplace has no download numbers ({})", e.getClass().getSimpleName());
            return null;
        }
    }

    private static Map<String, Long> counts(JsonNode json) {
        Map<String, Long> counts = new TreeMap<>();
        json.properties().forEach(entry -> counts.put(entry.getKey(), Math.max(0, entry.getValue().asLong())));
        return counts;
    }

    /** The messages of the network layer are not written for people, and may contain the address with the key. */
    private static String problem(String general, IOException e) {
        logger.warn("{} ({})", general, e.getClass().getSimpleName());
        return e instanceof Problem ? e.getMessage() : general;
    }

    private static void requireIdentity(byte[] jar, Catalogue.Entry entry) throws IOException {
        try (JarInputStream stream = new JarInputStream(new ByteArrayInputStream(jar))) {
            Attributes manifest = stream.getManifest() == null ? new Attributes() : stream.getManifest().getMainAttributes();
            if (!entry.id().equals(manifest.getValue("Plugin-Id")) || !entry.version().equals(manifest.getValue("Plugin-Version"))) {
                throw new Problem("The download is another plugin than the catalogue says. Nothing was installed.");
            }
        }
    }

    private void requireInstalled(String id) throws IOException {
        if (!installed().containsKey(id)) {
            throw new IllegalArgumentException("This plugin is not installed.");
        }
    }

    /** The plugins the servers will load at their next start, by id. */
    private Map<String, Installed> installed() throws IOException {
        Map<String, Installed> installed = new TreeMap<>();
        // Oldest first, so of two jars with the same id the newer file wins, as it does in the servers.
        for (Installed plugin : present()) {
            installed.put(plugin.id(), plugin);
        }
        return installed;
    }

    /** The names of every jar of a plugin that is not marked as removed yet. */
    private List<String> jars(String id) throws IOException {
        return present().stream().filter(plugin -> plugin.id().equals(id)).map(plugin -> plugin.jar().getFileName().toString()).toList();
    }

    private List<Installed> present() throws IOException {
        if (!Files.isDirectory(folder)) {
            return List.of();
        }

        Set<String> removed = PluginFolder.readState(folder).removed();
        List<Path> files;
        try (Stream<Path> all = Files.list(folder)) {
            files = all.filter(file -> file.toString().endsWith(".jar") && !removed.contains(file.getFileName().toString()))
                    .sorted(Comparator.comparingLong(file -> file.toFile().lastModified()))
                    .toList();
        }

        List<Installed> plugins = new ArrayList<>();
        for (Path file : files) {
            try (JarFile jar = new JarFile(file.toFile())) {
                Attributes manifest = jar.getManifest() == null ? new Attributes() : jar.getManifest().getMainAttributes();
                String id = manifest.getValue("Plugin-Id");
                if (id != null) {
                    plugins.add(new Installed(id, String.valueOf(manifest.getValue("Plugin-Version")), file));
                }
            } catch (IOException e) {
                logger.warn("<{}> is not a readable jar", file.getFileName());
            }
        }
        return plugins;
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
