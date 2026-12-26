package com.osuserverlist.koneko.marketplace;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.security.Signature;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * What a marketplace offers, read from its {@code index.json}.
 *
 * <p>The signature covers the exact bytes of the file, and the file names the checksum of everything else. So whoever runs the
 * web server, or sits between it and this site, can withhold a plugin but not change one.</p>
 *
 * @param themesSha256 checksum of {@code themes.json}, or null when there are no themes
 */
public record Catalogue(List<Entry> plugins, String themesSha256) {

    static final String ID = "[a-z0-9][a-z0-9-]{1,40}";
    /** The name of a picture is the checksum of its content, so the signed name is all it takes to check the file. */
    static final String IMAGE = "[0-9a-f]{64}\\.(webp|png|jpg)";
    static final String VERSION = "[0-9A-Za-z][0-9A-Za-z.-]{0,30}";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * @param file   where the jar is, relative to the index
     * @param details a longer text for the plugin's own page, may be empty
     * @param images names of its pictures in {@code images/}, the main one first
     * @param source where the source archive is, relative to the index, or null for a closed plugin
     */
    public record Entry(String id, String name, String version, String author, String description, String details,
            List<String> images, List<String> servers, int api, boolean free, String file, String source, String sha256, int size) {
    }

    /** @throws IOException when the index was not signed with the key, or makes no sense */
    public static Catalogue verify(byte[] index, String signature, PublicKey key) throws IOException {
        try {
            Signature verifier = Signature.getInstance("Ed25519");
            verifier.initVerify(key);
            verifier.update(index);
            if (!verifier.verify(Base64.getDecoder().decode(signature.trim()))) {
                throw new Marketplace.Problem("The catalogue is not signed by OpenBancho, so nothing from it is used.");
            }
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new Marketplace.Problem("The catalogue is not signed by OpenBancho, so nothing from it is used.");
        }

        JsonNode json = MAPPER.readTree(index);
        if (json.path("schema").asInt() != 1) {
            throw new Marketplace.Problem("The marketplace needs a newer version of this website.");
        }

        List<Entry> plugins = new ArrayList<>();
        for (JsonNode plugin : json.path("plugins")) {
            plugins.add(entry(plugin));
        }

        String themes = json.path("themes").path("sha256").asText("");
        return new Catalogue(plugins, themes.isEmpty() ? null : themes);
    }

    /** The pictures of a plugin or theme. */
    static List<String> images(JsonNode json) throws IOException {
        List<String> images = new ArrayList<>();
        for (JsonNode image : json.path("images")) {
            if (!image.asText().matches(IMAGE)) {
                throw new Marketplace.Problem("The catalogue contains an invalid entry.");
            }
            images.add(image.asText());
        }
        return images;
    }

    private static Entry entry(JsonNode json) throws IOException {
        List<String> servers = new ArrayList<>();
        json.path("servers").forEach(server -> servers.add(server.asText()));

        Entry entry = new Entry(json.path("id").asText(), json.path("name").asText(), json.path("version").asText(),
                json.path("author").asText(), json.path("description").asText(), json.path("details").asText(),
                images(json), servers, json.path("api").asInt(),
                json.path("access").asText().equals("free"), json.path("file").asText(),
                json.path("source").isTextual() ? json.path("source").asText() : null,
                json.path("sha256").asText(), json.path("size").asInt());

        // Id, version and file end up in paths. The signature says who wrote them, not that they are well-formed.
        String path = "artifacts/[0-9A-Za-z][0-9A-Za-z._-]*\\.jar";
        if (!entry.id().matches(ID) || !entry.version().matches(VERSION) || !entry.file().matches(path)
                || (entry.source() != null && !entry.source().matches(path)) || !entry.sha256().matches("[0-9a-f]{64}")) {
            throw new Marketplace.Problem("The catalogue contains an invalid entry.");
        }

        return entry;
    }
}
