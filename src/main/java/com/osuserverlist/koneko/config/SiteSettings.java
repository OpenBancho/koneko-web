package com.osuserverlist.koneko.config;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** What administrators change on /admin/site and /admin/settings: kept in its own file and laid over {@code config.yml}. */
public final class SiteSettings {

    private static final Logger logger = LoggerFactory.getLogger("SiteSettings");

    private static final Path FILE = Path.of(Env.CONFIG_DIR, "settings.json");

    /** The plugins section stays in config.yml: it is the way back in after a bad jar. */
    private static final Set<String> SECTIONS = Set.of("server", "links", "home", "frontend");

    private static final Set<String> AUDIENCES = Set.of("everyone", "members_link", "members", "nobody");
    private static final Pattern PAGE = Pattern.compile("/[A-Za-z0-9/_-]{1,100}");

    /** Pictures end up inside url() of a style sheet, so nothing that could close it. */
    private static final Pattern WEB_ADDRESS = Pattern.compile("https?://[^\\s\"'()<>\\\\]+");
    private static final Pattern OWN_ADDRESS = Pattern.compile("/([^/\\s\"'()<>\\\\][^\\s\"'()<>\\\\]*)?");

    private static final ObjectMapper MAPPER = new ObjectMapper().setDefaultMergeable(true);

    private SiteSettings() {
    }

    /** What is wrong with a setting, in words for whoever tried to save it. */
    public static final class Invalid extends Exception {
        Invalid(String message) {
            super(message);
        }
    }

    /** @return the saved settings on top of {@code base}, or just {@code base} when nothing (readable) was saved */
    public static SiteConfig load(SiteConfig base) {
        if (!Files.isRegularFile(FILE)) {
            return base;
        }
        try {
            return merge(base, MAPPER.readTree(FILE.toFile()), false);
        } catch (IOException | Invalid e) {
            logger.error("Could not read <{}>; using config.yml", FILE, e);
            return base;
        }
    }

    /** The sections an administrator may change. */
    public static ObjectNode view(SiteConfig config) {
        return MAPPER.<ObjectNode>valueToTree(config).retain(SECTIONS);
    }

    /** @return {@code base} with the changes, checked and ready for {@link #write} */
    public static SiteConfig change(SiteConfig base, JsonNode changes) throws Invalid {
        SiteConfig next = merge(base, changes, true);
        validate(next);
        return next;
    }

    /** Written next to the file first, so a crash never leaves half of it. */
    public static void write(SiteConfig config) throws IOException {
        Files.createDirectories(FILE.getParent());
        Path temporary = FILE.resolveSibling(FILE.getFileName() + ".tmp");
        MAPPER.writerWithDefaultPrettyPrinter().writeValue(temporary.toFile(), view(config));
        try {
            Files.move(temporary, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temporary, FILE, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static SiteConfig merge(SiteConfig base, JsonNode changes, boolean strict) throws Invalid {
        if (!changes.isObject() || hasNull(changes)) {
            throw new Invalid("The settings are not in the expected form.");
        }
        try {
            SiteConfig copy = MAPPER.treeToValue(MAPPER.valueToTree(base), SiteConfig.class);
            ObjectReader reader = MAPPER.readerForUpdating(copy);
            if (strict) {
                reader = reader.with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
            }
            return reader.readValue(changes.<ObjectNode>deepCopy().retain(SECTIONS));
        } catch (IOException e) {
            throw new Invalid("The settings are not in the expected form.");
        }
    }

    static void validate(SiteConfig config) throws Invalid {
        SiteConfig.ServerSection server = config.getServer();
        server.setName(text("The server name", server.getName(), 40));
        if (server.getName().isEmpty()) {
            throw new Invalid("The server needs a name.");
        }
        server.setTagline(text("The line under the name", server.getTagline(), 120));
        server.setDescription(text("The description", server.getDescription(), 4000));
        server.setProfileBanner(address("The default profile banner", server.getProfileBanner(), false));

        SiteConfig.LinksSection links = config.getLinks();
        links.setDiscord(address("The Discord invite", links.getDiscord(), false));
        links.setGithub(address("The GitHub link", links.getGithub(), false));
        links.setApiDocs(address("The API documentation link", links.getApiDocs(), true));

        SiteConfig.HomeSection home = config.getHome();
        home.setHeroImage(address("The front page picture", home.getHeroImage(), true));
        home.setLogoImage(address("The logo", home.getLogoImage(), true));
        home.setAnnouncement(text("The announcement", home.getAnnouncement(), 200));
        home.setAnnouncementLink(address("The announcement link", home.getAnnouncementLink(), true));
        for (int size : new int[] { home.getLeaderboardSize(), home.getNewPlayersSize(), home.getTopScoresSize() }) {
            if (size < 1 || size > 50) {
                throw new Invalid("A list on the front page can have 1 to 50 rows.");
            }
        }
        if (home.getLeaderboardMode() < 0 || home.getLeaderboardMode() > 8) {
            throw new Invalid("There is no such game mode.");
        }

        Map<String, String> pages = config.getFrontend().getPages();
        for (Map.Entry<String, String> page : pages.entrySet()) {
            if (!PAGE.matcher(page.getKey()).matches() || !AUDIENCES.contains(page.getValue())) {
                throw new Invalid("The settings are not in the expected form.");
            }
        }
        if ("nobody".equals(pages.get("/u"))) {
            throw new Invalid("Player profiles cannot be hidden from everybody: players need their own.");
        }
        pages.values().removeIf("everyone"::equals);
    }

    private static String text(String what, String value, int limit) throws Invalid {
        String text = value == null ? "" : value.strip();
        if (text.length() > limit) {
            throw new Invalid(what + " can have at most " + limit + " characters.");
        }
        return text;
    }

    private static String address(String what, String value, boolean ownPages) throws Invalid {
        String address = text(what, value, 300);
        if (address.isEmpty() || WEB_ADDRESS.matcher(address).matches()
                || ownPages && OWN_ADDRESS.matcher(address).matches()) {
            return address;
        }
        throw new Invalid(what + " must be an address that starts with https://"
                + (ownPages ? " or, for something on this site, with /." : "."));
    }

    private static boolean hasNull(JsonNode node) {
        for (JsonNode child : node) {
            if (child.isNull() || hasNull(child)) {
                return true;
            }
        }
        return false;
    }
}
