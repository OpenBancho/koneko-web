package com.osuserverlist.koneko.marketplace;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.osuserverlist.koneko.plugin.PluginFolder;
import com.osuserverlist.koneko.theme.InstalledThemes;

class MarketplaceTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String URL = "https://market.example/";
    private static final String ACCESS_KEY = "k".repeat(43);

    @TempDir
    Path temp;

    private Path folder;
    private KeyPair keys;
    private InstalledThemes themes;
    private Marketplace marketplace;

    /** The web server: address to content. */
    private final Map<String, byte[]> web = new HashMap<>();
    private boolean offline;

    @BeforeEach
    void open() throws Exception {
        folder = temp.resolve("plugins");
        themes = new InstalledThemes(temp.resolve("themes"));
        keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        marketplace = new Marketplace(folder, temp.resolve(".config/marketplace.json"), themes, URL,
                Base64.getEncoder().encodeToString(keys.getPublic().getEncoded()), (uri, maxBytes) -> {
                    if (offline) {
                        throw new IOException("no route to " + uri);
                    }
                    byte[] content = web.get(uri.toString());
                    if (content == null) {
                        throw new Marketplace.NotFound();
                    }
                    return content;
                });
    }

    private static byte[] jar(String id, String version) throws IOException {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().putValue("Plugin-Id", id);
        manifest.getMainAttributes().putValue("Plugin-Version", version);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        new JarOutputStream(bytes, manifest).close();
        return bytes.toByteArray();
    }

    private static String sha256(byte[] content) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    }

    /** Puts the jar on the web server and returns its catalogue entry. */
    private Map<String, Object> offer(String base, String id, String version) throws Exception {
        byte[] jar = jar(id, version);
        String file = "artifacts/" + id + "-" + version + ".jar";
        web.put(base + file, jar);

        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("id", id);
        entry.put("name", id);
        entry.put("version", version);
        entry.put("servers", List.of("koneko", "bancho"));
        entry.put("api", 1);
        entry.put("access", "free");
        entry.put("file", file);
        entry.put("sha256", sha256(jar));
        entry.put("size", jar.length);
        return entry;
    }

    private byte[] publish(String base, Object... plugins) throws Exception {
        byte[] offered = web.getOrDefault(base + "themes.json", "[]".getBytes());
        web.put(base + "themes.json", offered);
        byte[] index = MAPPER.writeValueAsBytes(Map.of("schema", 1, "plugins", plugins, "themes", Map.of("sha256", sha256(offered))));
        Signature signer = Signature.getInstance("Ed25519");
        signer.initSign(keys.getPrivate());
        signer.update(index);
        web.put(base + "index.json", index);
        web.put(base + "index.json.sig", Base64.getEncoder().encode(signer.sign()));
        return index;
    }

    private List<String> files() throws IOException {
        if (!Files.exists(folder)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(file -> file.getFileName().toString()).filter(name -> !name.equals("state.json")).sorted().toList();
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> plugin(String id) throws IOException {
        List<Map<String, Object>> plugins = (List<Map<String, Object>>) marketplace.view(true).get("plugins");
        return plugins.stream().filter(plugin -> plugin.get("id").equals(id)).findFirst().orElse(null);
    }

    @Test
    void installsWhatTheCatalogueOffers() throws Exception {
        publish(URL, offer(URL, "hello", "1.0.0"));

        assertNull(plugin("hello").get("installed"));
        marketplace.install("hello");

        assertEquals(List.of("hello-1.0.0.jar"), files());
        assertEquals("1.0.0", plugin("hello").get("installed"));
        assertEquals(Map.of("koneko", "not reporting", "bancho", "not reporting"), plugin("hello").get("servers"));
        assertThrows(IllegalArgumentException.class, () -> marketplace.install("other"));
    }

    /** Puts the picture on the web server and returns the name it has in the catalogue. */
    private String picture(String base, byte[] content) throws Exception {
        String name = sha256(content) + ".webp";
        web.put(base + "images/" + name, content);
        return name;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> theme(String id) throws IOException {
        List<Map<String, Object>> all = (List<Map<String, Object>>) marketplace.view(true).get("themes");
        return all.stream().filter(theme -> theme.get("id").equals(id)).findFirst().orElse(null);
    }

    @Test
    void picturesAreCheckedAndNeverShowTheKey() throws Exception {
        String secret = URL + "private/" + ACCESS_KEY + "/";
        String name = picture(secret, new byte[] { 1, 2 });
        Map<String, Object> closed = offer(secret, "closed", "1.0.0");
        closed.put("images", List.of(name));
        publish(URL);
        publish(secret, closed);

        assertThrows(Marketplace.NotFound.class, () -> marketplace.image(name));
        marketplace.setAccessKey(ACCESS_KEY);
        assertArrayEquals(new byte[] { 1, 2 }, marketplace.image(name));
        assertEquals(List.of("/admin/api/marketplace/image/" + name), plugin("closed").get("images"));
        assertThrows(Marketplace.NotFound.class, () -> marketplace.image("../index.json"));

        web.put(secret + "images/" + name, new byte[] { 6, 6 });
        assertThrows(Marketplace.Problem.class, () -> marketplace.image(name));

        closed.put("images", List.of("../../x.png"));
        byte[] index = publish(secret, closed);
        String signature = new String(web.get(secret + "index.json.sig"));
        assertThrows(IOException.class, () -> Catalogue.verify(index, signature, keys.getPublic()));
    }

    @Test
    void themesAreInstalledWithTheirPicture() throws Exception {
        String name = picture(URL, new byte[] { 7 });
        web.put(URL + "themes.json", MAPPER.writeValueAsBytes(List.of(
                Map.of("id", "night", "name", "Night", "version", "1.0.0", "images", List.of(name)))));
        publish(URL);

        assertNull(theme("night").get("installed"));
        Marketplace.ThemeDownload download = marketplace.theme("night");
        assertFalse(download.theme().containsKey("images"));
        themes.save(download.theme(), download.image(), download.imageType());
        assertEquals("1.0.0", theme("night").get("installed"));

        // A theme of the operator's own, and the marketplace being away, hide nothing that is installed.
        themes.save(Map.of("id", "mine", "name", "Mine"), null, null);
        offline = true;
        assertEquals("Mine", theme("mine").get("name"));
        assertEquals(List.of("/admin/api/themes/image/night"), theme("night").get("images"));
        assertThrows(IllegalArgumentException.class, () -> marketplace.theme("mine"));
    }

    @Test
    void downloadNumbersAreOnlyAHint() throws Exception {
        String secret = URL + "private/" + ACCESS_KEY + "/";
        web.put(URL + "themes.json", MAPPER.writeValueAsBytes(List.of(Map.of("id", "night", "name", "Night", "version", "1.0.0"))));
        publish(URL, offer(URL, "hello", "1.0.0"), offer(URL, "fresh", "1.0.0"));
        publish(secret, offer(secret, "closed", "1.0.0"));
        marketplace.setAccessKey(ACCESS_KEY);
        assertNull(plugin("hello").get("downloads"));

        web.put(URL + "downloads.json", "{\"plugins\":{\"hello\":3,\"closed\":9},\"themes\":{\"night\":2}}".getBytes());
        assertEquals(3L, plugin("hello").get("downloads"));
        assertEquals(0L, plugin("fresh").get("downloads"));
        assertEquals(2L, theme("night").get("downloads"));
        assertNull(plugin("closed").get("downloads"));

        web.put(URL + "downloads.json", "<html>".getBytes());
        assertNull(plugin("hello").get("downloads"));
        assertNull(marketplace.view(true).get("error"));
    }

    @Test
    void refusesAChangedCatalogue() throws Exception {
        byte[] index = publish(URL, offer(URL, "hello", "1.0.0"));
        web.put(URL + "index.json", new String(index).replace("1.0.0", "1.0.1").getBytes());

        assertNull(plugin("hello"));
        assertTrue(marketplace.view(true).get("error").toString().contains("not signed by OpenBancho"));

        web.put(URL + "index.json", index);
        web.put(URL + "index.json.sig", "nonsense!".getBytes());
        assertNull(plugin("hello"));
    }

    @Test
    void refusesADownloadThatWasChanged() throws Exception {
        publish(URL, offer(URL, "hello", "1.0.0"));
        web.put(URL + "artifacts/hello-1.0.0.jar", jar("hello", "6.6.6"));

        assertThrows(IOException.class, () -> marketplace.install("hello"));
        assertEquals(List.of(), files());
    }

    @Test
    void refusesAJarWithAnotherId() throws Exception {
        Map<String, Object> entry = offer(URL, "hello", "1.0.0");
        entry.put("id", "greeter");
        publish(URL, entry);

        assertThrows(IOException.class, () -> marketplace.install("greeter"));
        assertEquals(List.of(), files());
    }

    @Test
    void refusesPathTricks() throws Exception {
        for (Map<String, String> trick : List.of(Map.of("id", "../x"), Map.of("version", "../x"), Map.of("version", "1/../../x"),
                Map.of("file", "../x.jar"), Map.of("file", "artifacts/../../x.jar"), Map.of("file", "https://evil.example/x.jar"),
                Map.of("source", "//evil.example/x.jar"))) {
            Map<String, Object> entry = offer(URL, "hello", "1.0.0");
            entry.putAll(trick);
            byte[] index = publish(URL, entry);
            String signature = new String(web.get(URL + "index.json.sig"));
            assertThrows(IOException.class, () -> Catalogue.verify(index, signature, keys.getPublic()), trick.toString());
        }
    }

    @Test
    void refusesANewerApi() throws Exception {
        Map<String, Object> entry = offer(URL, "hello", "1.0.0");
        entry.put("api", PluginFolder.API + 1);
        publish(URL, entry);

        assertEquals(false, plugin("hello").get("compatible"));
        assertThrows(IllegalArgumentException.class, () -> marketplace.install("hello"));
    }

    @Test
    void updateMarksTheOldJarAsRemoved() throws Exception {
        publish(URL, offer(URL, "hello", "1.0.0"));
        marketplace.install("hello");
        publish(URL, offer(URL, "hello", "1.1.0"));

        assertEquals("1.1.0", plugin("hello").get("version"));
        marketplace.setEnabled("hello", false);
        marketplace.install("hello");

        assertEquals("1.1.0", plugin("hello").get("installed"));
        assertEquals(false, plugin("hello").get("enabled"));
        assertEquals(Set.of("hello-1.0.0.jar"), PluginFolder.readState(folder).removed());
    }

    @Test
    void removedPluginCanBeInstalledAgain() throws Exception {
        publish(URL, offer(URL, "hello", "1.0.0"));
        marketplace.install("hello");
        marketplace.setEnabled("hello", false);
        assertEquals(false, plugin("hello").get("enabled"));

        marketplace.remove("hello");
        assertNull(plugin("hello").get("installed"));
        assertEquals(Set.of("hello-1.0.0.jar"), PluginFolder.readState(folder).removed());
        assertThrows(IllegalArgumentException.class, () -> marketplace.remove("hello"));

        marketplace.install("hello");
        assertEquals("1.0.0", plugin("hello").get("installed"));
        assertEquals(true, plugin("hello").get("enabled"));
        assertEquals(PluginFolder.State.empty(), PluginFolder.readState(folder));
    }

    @Test
    void installedPluginsStayListedWhenOffline() throws Exception {
        publish(URL, offer(URL, "hello", "1.0.0"));
        marketplace.install("hello");
        offline = true;

        assertEquals("1.0.0", plugin("hello").get("installed"));
        assertEquals("The marketplace cannot be reached right now.", marketplace.view(true).get("error"));
        assertDoesNotThrow(() -> marketplace.remove("hello"));
    }

    @Test
    void keyOpensClosedPlugins() throws Exception {
        String secret = URL + "private/" + ACCESS_KEY + "/";
        publish(URL, offer(URL, "hello", "1.0.0"));
        publish(secret, offer(secret, "closed", "1.0.0"));

        assertNull(plugin("closed"));
        assertThrows(IllegalArgumentException.class, () -> marketplace.setAccessKey("../../x"));
        assertThrows(IllegalArgumentException.class, () -> marketplace.setAccessKey("x".repeat(43)));
        assertEquals(false, marketplace.view(false).get("hasKey"));

        marketplace.setAccessKey(ACCESS_KEY);
        marketplace.install("closed");
        assertEquals(List.of("closed-1.0.0.jar"), files());

        offline = true;
        assertFalse(MAPPER.writeValueAsString(marketplace.view(true)).contains(ACCESS_KEY));
        offline = false;

        web.keySet().removeIf(address -> address.startsWith(secret));
        assertTrue(marketplace.view(true).get("keyError").toString().contains("not valid any more"));
        assertEquals("1.0.0", plugin("closed").get("installed"));
        assertEquals("1.0.0", plugin("hello").get("version"));

        marketplace.setAccessKey("");
        assertEquals(false, marketplace.view(false).get("hasKey"));
    }

    @Test
    void showsWhatEachServerDoes() throws Exception {
        publish(URL, offer(URL, "hello", "1.0.0"));
        marketplace.install("hello");
        PluginFolder.writeStatus(folder, "koneko", Map.of("hello", new PluginFolder.Status("1.0.0", "started")));
        PluginFolder.writeStatus(folder, "bancho", Map.of("hello", new PluginFolder.Status("1.0.0", "failed")));
        PluginFolder.writeStatus(folder, "lazer", Map.of("hello", new PluginFolder.Status("1.0.0", "other-server")));
        assertEquals(Map.of("koneko", "running", "bancho", "failed"), plugin("hello").get("servers"));

        marketplace.setEnabled("hello", false);
        assertEquals(Map.of("koneko", "restart needed", "bancho", "off"), plugin("hello").get("servers"));

        marketplace.remove("hello");
        assertEquals(Map.of("koneko", "restart needed"), plugin("hello").get("servers"));
    }

    @Test
    void addressMustBeSafe() {
        Marketplace.Fetcher none = (URI uri, int maxBytes) -> new byte[0];
        assertThrows(IllegalArgumentException.class, () -> new Marketplace(folder, temp.resolve("none.json"), themes, "http://market.example", "", none));
        assertDoesNotThrow(() -> new Marketplace(folder, temp.resolve("none.json"), themes, "", "", none).view(false));
    }
}
