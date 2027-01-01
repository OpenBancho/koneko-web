package com.osuserverlist.koneko.theme;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.osuserverlist.koneko.App;
import com.osuserverlist.koneko.config.Env;

/**
 * The look of the site: one of the installed themes, or the default.
 *
 * <p>A theme is not configuration. It comes from somebody else, it can carry CSS and
 * JavaScript, and it ends up in front of every visitor - so it is handled as untrusted input
 * until a browser confines it. {@link ThemeSecurity} decides what CSS may be applied, this
 * class decides what is active and what a browser is told, and the frontend's theme runtime
 * confines the JavaScript in a frame with an opaque origin.
 *
 * <h2>Why the approval carries a hash</h2>
 *
 * <p>Approving a theme's JavaScript records a fingerprint of the theme. A later version of the
 * same theme loses that approval instead of shipping something nobody looked at.
 *
 * <p>{@link #getPublicBootstrap()} runs on the render path of every page. It reads an immutable
 * snapshot out of an {@link AtomicReference} and takes no lock.
 */
public final class ThemeService {

    private static final Logger logger = LoggerFactory.getLogger("ThemeService");
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Path CONFIG_PATH = Path.of(Env.CONFIG_DIR, "theme-settings.json");

    private static final InstalledThemes INSTALLED = new InstalledThemes(Path.of(Env.CONFIG_DIR, "themes"));

    /**
     * Everything a page needs to know, as one immutable object.
     *
     * <p>Replaced wholesale rather than mutated field by field, so a render can never observe
     * a half-applied change - an active theme whose CSS has already been swapped, for instance.
     */
    private record State(
            String activeThemeId,
            Map<String, Object> activeTheme,
            String activeFingerprint,
            String approvedBy,
            String approvedAt,
            boolean jsApproved,
            String lastError) {

        static State initial() {
            return new State(null, null, null, null, null, false, null);
        }

        State withError(String error) {
            return new State(activeThemeId, activeTheme, activeFingerprint, approvedBy, approvedAt, jsApproved, error);
        }
    }

    private static final AtomicReference<State> STATE = new AtomicReference<>(State.initial());

    /** Held by anything that writes. The render path never asks for it. */
    private static final Object WRITE_LOCK = new Object();

    private ThemeService() {
    }

    /** Reads the stored settings. */
    public static void init() {
        synchronized (WRITE_LOCK) {
            loadConfig();
        }

        State state = STATE.get();

        logger.info("ThemeService ready. Active theme: <{}>, custom JS allowed: {}",
                state.activeThemeId() == null ? "none" : state.activeThemeId(),
                App.env.isThemeCustomJsAllowed());

        if (state.activeThemeId() != null && !state.jsApproved()
                && state.activeTheme() != null && state.activeTheme().get("custom_js") != null) {
            logger.info("Active theme <{}> carries custom JS that was not approved; "
                    + "it will not be sent to browsers.", state.activeThemeId());
        }
    }

    /**
     * What a page is told about the current theme.
     *
     * <p>The custom JavaScript is stripped unless the deployment allows it and a staff member
     * approved this exact payload. Stripping it here rather than in the browser means the
     * decision is not one a page can be talked out of.
     */
    public static Map<String, Object> getPublicBootstrap() {
        State state = STATE.get();

        Map<String, Object> bootstrap = new LinkedHashMap<>();
        boolean live = state.activeTheme() != null;

        bootstrap.put("enabled", live);
        bootstrap.put("activeThemeId", live ? state.activeThemeId() : null);

        if (!live) {
            bootstrap.put("active", null);
            bootstrap.put("jsEnabled", false);
            return bootstrap;
        }

        boolean jsLive = App.env.isThemeCustomJsAllowed() && state.jsApproved();

        Map<String, Object> theme = new LinkedHashMap<>(state.activeTheme());
        // Already in the page, see head().
        theme.keySet().removeAll(List.of("custom_css", "css", "css_variables", "previews"));

        if (!jsLive) {
            theme.remove("custom_js");
        }

        bootstrap.put("active", theme);
        bootstrap.put("jsEnabled", jsLive && theme.get("custom_js") != null);

        return bootstrap;
    }

    /**
     * Pages a theme's stylesheet stays away from: it can restyle and move anything, which is no cosmetic risk next to a
     * password field. The pages for themes are among them so that a stylesheet gone wrong can still be taken back. Colours and the
     * layout are chosen from a fixed set and apply everywhere. {@code theme-runtime.vue} has the same list.
     */
    static boolean stylesheetAllowed(String path) {
        return !path.toLowerCase(Locale.ROOT).matches("/(login|register|settings|reset|verify|admin/verify|admin/theme).*");
    }

    /** The attributes of {@code <html>} for the active theme, so that the page has its layout before any script runs. */
    public static String htmlAttributes() {
        State state = STATE.get();
        return state.activeTheme() == null ? "" : ThemeLayout.attributes(state.activeTheme().get("layout"));
    }

    /** The active theme's colours and stylesheet for the head of a page. */
    public static String head(String path) {
        State state = STATE.get();
        return state.activeTheme() == null ? "" : head(state.activeTheme(), stylesheetAllowed(path));
    }

    static String head(Map<String, Object> theme, boolean stylesheet) {
        StringBuilder css = new StringBuilder();
        if (theme.get("css_variables") instanceof Map<?, ?> variables && !variables.isEmpty()) {
            // Twice the same, so it wins against the colours of a section in tokens.css.
            css.append(":root:root {");
            variables.forEach((name, value) -> css.append(name).append(':').append(value).append(';'));
            css.append("}\n");
        }
        if (stylesheet) {
            for (String part : List.of("custom_css", "css")) {
                if (theme.get(part) instanceof String text) {
                    css.append(text).append('\n');
                }
            }
        }
        // The only thing that ends a style element. In CSS the escaped slash means the same.
        return css.isEmpty() ? "" : "<style id=\"koneko-theme-css\">" + css.toString().replace("</", "<\\/") + "</style>";
    }

    /** The id of a theme made on this server. The marketplace has no such ids. */
    private static final String OWN = "own-";

    static boolean isOwn(Object id) {
        return String.valueOf(id).startsWith(OWN);
    }

    /** One installed theme as it is. */
    public static Map<String, Object> get(String id) throws IOException {
        return INSTALLED.get(id);
    }

    /**
     * Saves a theme made on this server. An active one changes on the site right away.
     *
     * @param sent       what a plugin sent; only what an own theme can have is taken from it
     * @param stylesheet whether this person may write CSS, otherwise the theme keeps what it or the one it was copied from has
     * @return the theme's id
     */
    public static String saveOwn(Map<String, Object> sent, boolean stylesheet, String staffName) throws IOException {
        String name = String.valueOf(sent.getOrDefault("name", "")).strip();
        if (name.isEmpty() || name.length() > 60) {
            throw new IllegalArgumentException("The theme needs a name of at most 60 characters.");
        }

        synchronized (WRITE_LOCK) {
            String id = String.valueOf(sent.getOrDefault("id", ""));
            Map<String, Object> before = id.isEmpty() ? null : INSTALLED.get(id);
            boolean own = isOwn(id) && before != null;
            if (!own) {
                id = OWN + Long.toString(System.currentTimeMillis(), 36);
                if (INSTALLED.list().stream().filter(theme -> isOwn(theme.get("id"))).count() >= 50) {
                    throw new IllegalArgumentException("There are 50 own themes already. Delete one first.");
                }
            }

            Map<String, Object> theme = new LinkedHashMap<>();
            theme.put("id", id);
            theme.put("name", name);
            theme.put("version", "1.0.0");
            theme.put("author", staffName);
            for (String key : List.of("description", "css_variables", "layout", "pages", "particles")) {
                if (sent.get(key) != null) {
                    theme.put(key, sent.get(key));
                }
            }
            Object css = stylesheet ? sent.get("custom_css") : before == null ? null : before.get("custom_css");
            if (css instanceof String text && !text.isBlank()) {
                theme.put("custom_css", text);
            }

            theme = sanitise(theme);
            INSTALLED.save(theme, null, null);
            if (id.equals(STATE.get().activeThemeId())) {
                activateTheme(id, false, staffName);
            }
            logger.info("Staff <{}> saved the theme <{}> ({})", staffName, name, id);
            return id;
        }
    }

    /** Deletes a theme made on this server. */
    public static void removeOwn(String id, String staffName) throws IOException {
        if (!isOwn(id)) {
            throw new IllegalArgumentException("Themes of the marketplace are removed in the marketplace.");
        }
        remove(id, staffName);
    }

    /** The installed themes, for {@code Marketplace}. */
    public static InstalledThemes installed() {
        return INSTALLED;
    }

    /** What the staff panel shows: every theme there is to choose from, and which one is active. */
    public static Map<String, Object> getAdminState() throws IOException {
        State state = STATE.get();

        List<Map<String, Object>> themes = new ArrayList<>(INSTALLED.list());
        // Its file may have been deleted by hand. It still styles the site, so it stays visible.
        if (state.activeTheme() != null
                && themes.stream().noneMatch(theme -> theme.get("id").equals(state.activeThemeId()))) {
            themes.add(state.activeTheme());
        }

        Map<String, Object> view = new LinkedHashMap<>();
        view.put("activeThemeId", state.activeThemeId());
        view.put("themes", themes.stream().map(ThemeService::summary).toList());
        view.put("error", state.lastError());
        return view;
    }

    private static Map<String, Object> summary(Map<String, Object> theme) {
        Map<String, Object> summary = new LinkedHashMap<>();
        for (String key : List.of("id", "name", "description", "author", "version", "accent_color", "css_variables")) {
            summary.put(key, theme.get(key));
        }

        String id = String.valueOf(theme.get("id"));
        summary.put("own", isOwn(id));
        summary.put("layout", ThemeLayout.layout(theme.get("layout")));
        summary.put("image", INSTALLED.image(id) != null ? "/admin/api/themes/image/" + id : theme.get("preview_image"));
        // Only worth a question when the answer changes something.
        summary.put("scripts", theme.get("custom_js") != null && App.env.isThemeCustomJsAllowed());
        return summary;
    }

    /**
     * Puts an installed theme live.
     *
     * <p>{@code jsConsent} is the record of a staff member accepting what a theme's JavaScript
     * can still do from inside its sandbox. It is bound to this payload's fingerprint, so it
     * does not carry over to a different version of the same theme. Without it the theme is
     * applied without its JavaScript rather than refused.
     *
     * @param jsConsent whether the staff member accepted the JavaScript risk
     * @param staffName who approved it, for the log
     */
    public static void activateTheme(String themeId, boolean jsConsent, String staffName) throws IOException {
        synchronized (WRITE_LOCK) {
            Map<String, Object> target = INSTALLED.get(themeId);
            if (target == null) {
                throw new IllegalArgumentException("This theme is not installed.");
            }

            // Validated before anything is stored, so a theme with unusable CSS fails here
            // with a message rather than on every page afterwards.
            Map<String, Object> sanitised = sanitise(target);
            String fingerprint = fingerprintOf(sanitised);
            boolean carriesJs = sanitised.get("custom_js") != null;

            STATE.set(new State(themeId, sanitised, fingerprint, staffName, Instant.now().toString(),
                    carriesJs && jsConsent, null));

            saveConfig();

            if (carriesJs) {
                // Worth a line of its own: this is the moment a deployment starts serving
                // third party code, and the log is where that has to be visible afterwards.
                logger.warn("Staff <{}> activated theme <{}> carrying custom JS. "
                        + "Consent: {}. Server allows JS: {}. Fingerprint: {}",
                        staffName, themeId, jsConsent, App.env.isThemeCustomJsAllowed(), fingerprint);
            } else {
                logger.info("Staff <{}> activated theme <{}>. Fingerprint: {}",
                        staffName, themeId, fingerprint);
            }
        }
    }

    public static void deactivateTheme(String staffName) {
        synchronized (WRITE_LOCK) {
            STATE.set(State.initial());
            saveConfig();
        }

        logger.info("Staff <{}> went back to the default look.", staffName);
    }

    /** Installs or updates a theme. An active one changes on the site right away, without any scripts it carries. */
    public static void install(Map<String, Object> theme, byte[] image, String imageType, String staffName) throws IOException {
        sanitise(theme);

        synchronized (WRITE_LOCK) {
            INSTALLED.save(theme, image, imageType);
            if (theme.get("id").equals(STATE.get().activeThemeId())) {
                activateTheme(String.valueOf(theme.get("id")), false, staffName);
            }
        }
    }

    /** Removes an installed theme. If it is active, the site goes back to the default look. */
    public static void remove(String themeId, String staffName) throws IOException {
        synchronized (WRITE_LOCK) {
            INSTALLED.remove(themeId);
            if (themeId.equals(STATE.get().activeThemeId())) {
                deactivateTheme(staffName);
            }
        }
    }

    /**
     * Drops what a theme may not carry and refuses what it may not contain.
     *
     * <p>The CSS is checked, the custom properties are filtered name by name, and the particle
     * counts are clamped - an unbounded count is a hung browser tab, which is the one thing a
     * sandbox cannot prevent.
     */
    private static Map<String, Object> sanitise(Map<String, Object> theme) {
        Map<String, Object> clean = new LinkedHashMap<>(theme);

        Object css = clean.get("custom_css");
        Object legacyCss = clean.get("css");

        if (css instanceof String text) {
            clean.put("custom_css", ThemeSecurity.requireSafeCss(text));
        }

        if (legacyCss instanceof String text) {
            clean.put("css", ThemeSecurity.requireSafeCss(text));
        }

        if (clean.get("css_variables") instanceof Map<?, ?> raw) {
            Map<String, String> variables = new LinkedHashMap<>();

            raw.forEach((key, value) -> {
                String name = String.valueOf(key);
                String text = String.valueOf(value);

                if (ThemeSecurity.isSafeVariableName(name)
                        && ThemeSecurity.isSafeVariableValue(text)) {
                    variables.put(name, text);
                } else {
                    logger.debug("Dropped theme variable <{}>: not an allowed name or value.", name);
                }
            });

            clean.put("css_variables", variables);
        }

        clean.put("layout", ThemeLayout.layout(clean.get("layout")));
        clean.put("pages", ThemeLayout.pages(clean.get("pages")));
        // Nothing of an older theme changes here, so its script stays approved.
        for (String part : List.of("layout", "pages")) {
            if (((Map<?, ?>) clean.get(part)).isEmpty()) {
                clean.remove(part);
            }
        }

        if (clean.get("particles") instanceof Map<?, ?> raw) {
            Map<String, Object> particles = new LinkedHashMap<>();
            raw.forEach((key, value) -> particles.put(String.valueOf(key), value));

            particles.put("count", clamp(particles.get("count"), 1, 300, 40));
            particles.put("speed", clamp(particles.get("speed"), 0, 10, 1));

            clean.put("particles", particles);
        }

        return clean;
    }

    private static double clamp(Object raw, double min, double max, double fallback) {
        if (!(raw instanceof Number number)) {
            return fallback;
        }

        return Math.min(max, Math.max(min, number.doubleValue()));
    }

    /** The fingerprint a script approval belongs to. */
    private static String fingerprintOf(Map<String, Object> theme) {
        try {
            // Sorted keys, so the same theme hashes the same way whatever order it arrived in.
            return ThemeSecurity.fingerprint(MAPPER.writer()
                    .with(com.fasterxml.jackson.databind.SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
                    .writeValueAsString(theme));
        } catch (Exception e) {
            throw new IllegalArgumentException("The theme could not be fingerprinted.", e);
        }
    }

    private static void loadConfig() {
        if (!Files.exists(CONFIG_PATH)) {
            return;
        }

        try {
            JsonNode root = MAPPER.readTree(Files.readString(CONFIG_PATH));

            // Older versions had a switch that kept a chosen theme from being shown.
            Map<String, Object> activeTheme = root.path("enabled").asBoolean(true) && root.path("activeTheme").isObject()
                    ? MAPPER.convertValue(root.get("activeTheme"), new TypeReference<>() {})
                    : null;

            String storedFingerprint = root.path("activeFingerprint").asText(null);
            boolean jsApproved = root.path("jsApproved").asBoolean(false);

            // A stored theme is re-checked on the way in, because the file it came from is
            // editable and because the rules may have tightened since it was written.
            if (activeTheme != null) {
                try {
                    activeTheme = sanitise(activeTheme);
                } catch (RuntimeException e) {
                    logger.warn("The stored theme no longer passes validation ({}). "
                            + "Starting without it.", e.getMessage());
                    activeTheme = null;
                    jsApproved = false;
                }
            }

            // An approval belongs to a payload. If the stored theme does not hash to the
            // stored fingerprint the file was edited by hand, and the approval is void.
            if (activeTheme != null && storedFingerprint != null
                    && !storedFingerprint.equals(fingerprintOf(activeTheme))) {
                logger.warn("The stored theme does not match its recorded fingerprint. "
                        + "Its custom JS will not run until it is approved again.");
                jsApproved = false;
            }

            STATE.set(activeTheme == null ? State.initial() : new State(
                    root.path("activeThemeId").asText(null),
                    activeTheme,
                    storedFingerprint,
                    root.path("approvedBy").asText(null),
                    root.path("approvedAt").asText(null),
                    jsApproved,
                    null));

            if (root.has("cachedThemes")) {
                installOlderThemes(root.get("cachedThemes"), activeTheme);
                saveConfig();
            }
        } catch (Exception e) {
            logger.warn("Could not read theme settings from {}: {}", CONFIG_PATH, e.getMessage());
        }
    }

    /** Versions before the marketplace kept the themes of a web address in the settings. They become installed themes. */
    private static void installOlderThemes(JsonNode cached, Map<String, Object> activeTheme) throws IOException {
        List<Map<String, Object>> themes = new ArrayList<>(MAPPER.convertValue(cached, new TypeReference<List<Map<String, Object>>>() {}));
        if (activeTheme != null) {
            // Last, because the version that is live is the one somebody approved.
            themes.add(activeTheme);
        }

        for (Map<String, Object> theme : themes) {
            try {
                INSTALLED.save(theme, null, null);
            } catch (IllegalArgumentException e) {
                logger.warn("Did not keep the theme <{}>: {}", theme.get("id"), e.getMessage());
            }
        }
    }

    /**
     * Writes the settings to disk and records the outcome in the state.
     *
     * <p>A failure here is not cosmetic: the change is already live in memory, so a staff
     * member who is told nothing sees the theme they asked for and then finds it gone after the
     * next restart. The message therefore goes into {@code lastError}, which the panel shows,
     * as well as into the log with its cause attached - a full disk and a read-only mount are
     * different problems and the stack trace is what tells them apart.
     *
     * <p>Called with {@link #WRITE_LOCK} held, and it updates the state itself - setting
     * {@code lastError} on failure and clearing it on success - so the caller must not
     * overwrite the state afterwards.
     */
    private static void saveConfig() {
        State state = STATE.get();

        try {
            Files.createDirectories(CONFIG_PATH.getParent());

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("activeThemeId", state.activeThemeId());
            data.put("activeTheme", state.activeTheme());
            data.put("activeFingerprint", state.activeFingerprint());
            data.put("approvedBy", state.approvedBy());
            data.put("approvedAt", state.approvedAt());
            data.put("jsApproved", state.jsApproved());

            Path tmp = CONFIG_PATH.resolveSibling(CONFIG_PATH.getFileName() + ".tmp");
            Files.writeString(tmp,
                    MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(data));
            try {
                Files.move(tmp, CONFIG_PATH, java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(tmp, CONFIG_PATH, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }

            // A successful write clears a previous failure. Done here rather than left to the
            // callers so that the banner cannot outlive the problem it describes if a future
            // caller forgets to reset it.
            if (state.lastError() != null) {
                STATE.set(state.withError(null));
            }
        } catch (Exception e) {
            logger.error("Could not save theme settings to {}. The change is live now but will "
                    + "be lost when the service restarts.", CONFIG_PATH, e);

            STATE.set(state.withError("This change is live but could not be written to " + CONFIG_PATH
                    + " (" + e.getClass().getSimpleName() + ": " + e.getMessage()
                    + "), so it will be lost when the service restarts."));
        }
    }
}
