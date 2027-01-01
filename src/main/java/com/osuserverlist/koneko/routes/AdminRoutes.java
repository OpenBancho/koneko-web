package com.osuserverlist.koneko.routes;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import com.osuserverlist.koneko.theme.ThemeService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.osuserverlist.koneko.App;
import com.osuserverlist.koneko.api.ApiException;
import com.osuserverlist.koneko.auth.Auth;
import com.osuserverlist.koneko.auth.StaffTwoFactor;
import com.osuserverlist.koneko.auth.UserSession;
import com.osuserverlist.koneko.auth.Verification;

import io.javalin.config.JavalinConfig;
import io.javalin.http.Context;

/**
 * The staff panel's path to the API.
 *
 * <p>The panel needs an access token for every call it makes, and that token lives in the
 * session on this side and must never reach the browser. So the panel talks to these routes
 * and these routes talk to the API, passing the body and the answer through unchanged.
 *
 * <p>The gate here is deliberately coarse: it only asks "is this account staff at all", which
 * is enough to keep the public out. It does not try to decide whether a nominator may wipe an
 * account, because the API already decides that, per endpoint, from the token's scopes and the
 * account's privileges. Duplicating those rules here would create a second copy to keep in
 * step, and the copy that drifts is the one that lets someone through.
 */
public final class AdminRoutes {

    private static final Logger logger = LoggerFactory.getLogger("AdminRoutes");

    /** Reads the one field the gate takes; the rest of what a browser posts there is ignored. */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    // The staff bits, mirrored from the API's Privileges. Used only to decide
    // whether the panel opens and whether the navigation shows a link.
    /** Opens the panel for its badges page, which a plugin adds; the API keeps the other sections closed. */
    private static final int TOURNEY_MANAGER = 1 << 10;
    private static final int NOMINATOR = 1 << 11;
    private static final int MODERATOR = 1 << 12;
    private static final int ADMINISTRATOR = 1 << 13;
    private static final int DEVELOPER = 1 << 14;

    private static final int STAFF_MASK = TOURNEY_MANAGER | NOMINATOR | MODERATOR | ADMINISTRATOR | DEVELOPER;

    /**
     * Who may change the site's theme.
     *
     * <p>Narrower than {@link #STAFF_MASK} on purpose, and the one place in this file where the
     * coarse gate is not enough. Every other route here forwards to the API, which decides for
     * itself what the caller's token may do; the theme routes have no API behind them, so this
     * is the only check there is. Activating a theme changes what every visitor's browser
     * loads, which is not something a beatmap nominator's bit should reach.
     */
    private static final int THEME_MASK = ADMINISTRATOR | DEVELOPER;

    /** What the panel may read, and where it comes from. */
    private static final Map<String, String> READS = Map.ofEntries(
            Map.entry("access", "/api/v1/admin/access"),
            Map.entry("players", "/api/v1/admin/players"),
            Map.entry("player", "/api/v1/admin/player"),
            Map.entry("logs", "/api/v1/admin/logs"),
            Map.entry("chat", "/api/v1/admin/chat"),
            Map.entry("requests", "/api/v1/admin/requests"),
            Map.entry("appeals", "/api/v1/admin/appeals"),
            Map.entry("system", "/api/v1/admin/system"),
            Map.entry("performance", "/api/v1/admin/performance"),
            Map.entry("mail", "/api/v1/admin/mail"),
            Map.entry("groups", "/api/v1/admin/groups"),
            Map.entry("group-members", "/api/v1/admin/groups/members"),
            Map.entry("pools", "/api/v1/admin/pools"),
            // The public addresses: with the session of a tournament manager they show secret pools and drafts too.
            Map.entry("pool", "/api/v1/tournaments/pool"),
            Map.entry("tournaments", "/api/v1/tournaments"),
            Map.entry("tournament", "/api/v1/tournaments/tournament"),
            Map.entry("removed-scores", "/api/v1/admin/removed-scores"),
            Map.entry("replay-check", "/api/v1/admin/replay-check"));

    /**
     * What the panel may do, and where it goes.
     *
     * <p>An allowlist rather than a prefix rewrite: a panel that can forward any path it likes
     * to the admin API is a panel that will eventually forward one nobody meant it to.
     */
    private static final Map<String, String> WRITES = Map.ofEntries(
            Map.entry("restrict", "/api/v1/admin/restrict"),
            Map.entry("unrestrict", "/api/v1/admin/unrestrict"),
            Map.entry("silence", "/api/v1/admin/silence"),
            Map.entry("unsilence", "/api/v1/admin/unsilence"),
            Map.entry("note", "/api/v1/admin/note"),
            Map.entry("wipe", "/api/v1/admin/wipe"),
            Map.entry("restore-scores", "/api/v1/admin/removed-scores/restore"),
            Map.entry("donator", "/api/v1/admin/donator"),
            Map.entry("privileges-add", "/api/v1/admin/privileges/add"),
            Map.entry("privileges-remove", "/api/v1/admin/privileges/remove"),
            Map.entry("name", "/api/v1/admin/user/name"),
            // Answers with a reset ticket rather than changing anything. The API keeps it
            // behind the developer privilege; the coarse gate here is unchanged on purpose.
            Map.entry("password-reset", "/api/v1/admin/user/password-reset"),
            Map.entry("country", "/api/v1/admin/user/country"),
            Map.entry("profile-clear", "/api/v1/admin/user/profile/clear"),
            Map.entry("alert", "/api/v1/admin/alert"),
            Map.entry("mail", "/api/v1/admin/mail"),
            Map.entry("mail-test", "/api/v1/admin/mail/test"),
            Map.entry("performance", "/api/v1/admin/performance"),
            Map.entry("beatmap-status", "/api/v1/admin/beatmap/status"),
            Map.entry("requests-resolve", "/api/v1/admin/requests/resolve"),
            // Groups: the page writes through one endpoint, membership through another.
            Map.entry("groups", "/api/v1/admin/groups"),
            Map.entry("group-members", "/api/v1/admin/groups/members"),
            Map.entry("pools", "/api/v1/admin/pools"),
            Map.entry("tournaments", "/api/v1/admin/tournaments"),
            Map.entry("clans", "/api/v1/admin/clans"));

    private AdminRoutes() {
    }

    public static void register(JavalinConfig config) {
        // Themes. Registered before the {action} routes below, which would otherwise
        // swallow these paths.
        config.routes.get("/admin/api/themes", AdminRoutes::getThemes);
        config.routes.get("/admin/api/themes/image/{id}", AdminRoutes::getThemeImage);
        config.routes.post("/admin/api/themes/select", AdminRoutes::selectTheme);
        config.routes.post("/admin/api/themes/delete", AdminRoutes::deleteTheme);
        config.routes.post("/admin/api/themes/reset", AdminRoutes::resetTheme);

        // The daily challenge lives in lazer.jar; the panel reaches it through here, with the website's own key.
        config.routes.get("/admin/api/daily", AdminRoutes::getDaily);
        config.routes.post("/admin/api/daily/set", AdminRoutes::setDaily);
        config.routes.post("/admin/api/daily/remove", AdminRoutes::removeDaily);

        // Multi-segment staff routes registered before /admin/api/{action}.
        config.routes.post("/admin/api/appeals/resolve", ctx -> forwardPost(ctx, "/api/v1/admin/appeals/resolve", "appeals-resolve"));
        config.routes.get("/admin/api/player/{id}/hashes", AdminRoutes::playerHashes);
        config.routes.post("/admin/api/player/{id}/recalc", AdminRoutes::playerRecalc);
        config.routes.post("/admin/api/score/delete", ctx -> forwardPost(ctx, "/api/v1/admin/score/delete", "score-delete"));

        config.routes.get("/admin/api/{action}", AdminRoutes::read);
        config.routes.post("/admin/api/{action}", AdminRoutes::write);
        // The gate itself, which is the one thing here that works before the gate is open.
        config.routes.post(StaffTwoFactor.PATH, AdminRoutes::stepUp);
    }

    /**
     * Whether an account may open the panel at all.
     *
     * <p>Shared with the view routes and the navigation. Being a bitmask, an administrator is
     * not implicitly a moderator: an account holds exactly the bits it was given, and the
     * sections it sees follow from those.
     */
    public static boolean isStaff(UserSession session) {
        return session != null && (session.getPrivileges() & STAFF_MASK) != 0;
    }

    /** Whether an account may read or change the site theme. */
    public static boolean mayManageThemes(UserSession session) {
        return session != null && (session.getPrivileges() & THEME_MASK) != 0;
    }

    /** Whether an account may install plugins, which means running code on the servers. */
    public static boolean mayManagePlugins(UserSession session) {
        return session != null && (session.getPrivileges() & DEVELOPER) != 0;
    }

    /**
     * The gate of the panel: staff, verified, and with the authenticator code answered.
     *
     * @return the session, or null when an answer has already been sent
     */
    public static UserSession requireStaff(Context ctx) {
        UserSession session = Auth.current(ctx);

        if (!isStaff(session)) {
            deny(ctx);
            return null;
        }

        // Staff or not, an account that has never logged into the game is not usable yet.
        // And being staff is not enough: the session has to have answered a code as well.
        if (Verification.blocksApi(ctx, session) || StaffTwoFactor.blocksApi(ctx, session)) {
            return null;
        }

        return session;
    }

    /** The same gate for a page: false when the visitor has been sent somewhere else. */
    public static boolean allowsPage(Context ctx) throws IOException {
        UserSession session = Auth.current(ctx);

        if (session == null) {
            ctx.redirect("/login");
            return false;
        }

        // Checked before the staff bits, because an unverified account has no business
        // reaching the panel even if someone handed it a moderator bit early.
        if (Verification.blocksPage(ctx)) {
            return false;
        }

        if (!isStaff(session)) {
            ctx.redirect("/");
            return false;
        }

        // The staff bits say who this account is; the code says it is really them at this
        // browser. The panel wants both.
        return !StaffTwoFactor.blocksPage(ctx, session);
    }

    static boolean isNumericId(String value, int maxLen) {
        return value != null && value.matches("\\d{1," + maxLen + "}");
    }

    private static void forwardPost(Context ctx, String path, String action) {
        UserSession session = requireStaff(ctx);
        if (session == null) {
            return;
        }
        try {
            JsonNode body = App.api.request("POST", path, null, ctx.body(),
                    "application/json", session.getTokens().getAccessToken());
            logger.info("Staff <{}> performed <{}>", session.getUsername(), action);
            Map<String, Object> answer = new LinkedHashMap<>();
            answer.put("status", "success");
            answer.put("body", body);
            ctx.header("Cache-Control", "private, no-store");
            ctx.json(answer);
        } catch (ApiException e) {
            fail(ctx, e, action);
        }
    }

    private static void playerHashes(Context ctx) {
        UserSession session = requireStaff(ctx);
        if (session == null) {
            return;
        }
        String id = ctx.pathParam("id");
        if (!isNumericId(id, 10)) {
            ctx.status(400).json(Map.of("status", "Invalid player id."));
            return;
        }
        try {
            JsonNode body = App.api.getAuthed("/api/v1/admin/player/hashes", Map.of("id", id),
                    session.getTokens().getAccessToken());
            ctx.header("Cache-Control", "private, no-store");
            ctx.json(body);
        } catch (ApiException e) {
            fail(ctx, e, "player-hashes");
        }
    }

    private static void playerRecalc(Context ctx) {
        UserSession session = requireStaff(ctx);
        if (session == null) {
            return;
        }
        String id = ctx.pathParam("id");
        if (!isNumericId(id, 10)) {
            ctx.status(400).json(Map.of("status", "Invalid player id."));
            return;
        }
        try {
            JsonNode body = App.api.request("POST", "/api/v1/admin/player/recalc", null,
                    "{\"id\":" + id + "}", "application/json",
                    session.getTokens().getAccessToken());
            logger.info("Staff <{}> recalculated PP for player <{}>", session.getUsername(), id);
            Map<String, Object> answer = new LinkedHashMap<>();
            answer.put("status", "success");
            answer.put("body", body);
            ctx.header("Cache-Control", "private, no-store");
            ctx.json(answer);
        } catch (ApiException e) {
            fail(ctx, e, "player-recalc");
        }
    }

    private static void read(Context ctx) {
        String action = ctx.pathParam("action");
        String path = READS.get(action);

        if (path == null) {
            ctx.status(404).json(Map.of("status", "Unknown panel request."));
            return;
        }

        UserSession session = requireStaff(ctx);

        if (session == null) {
            return;
        }

        try {
            JsonNode body = App.api.getAuthed(path, query(ctx),
                    session.getTokens().getAccessToken());

            // Staff data is never cacheable: a shared browser must not keep a
            // player list from someone else's session.
            ctx.header("Cache-Control", "private, no-store");
            ctx.json(body);
        } catch (ApiException e) {
            fail(ctx, e, action);
        }
    }

    private static void write(Context ctx) {
        String action = ctx.pathParam("action");
        String path = WRITES.get(action);

        if (path == null) {
            ctx.status(404).json(Map.of("status", "Unknown panel action."));
            return;
        }

        UserSession session = requireStaff(ctx);

        if (session == null) {
            return;
        }

        try {
            JsonNode body = App.api.request("POST", path, null, ctx.body(),
                    "application/json", session.getTokens().getAccessToken());

            // The API keeps the real audit trail. This line is for the web log, so
            // that a panel misbehaving is visible from this side too.
            logger.info("Staff <{}> performed <{}>", session.getUsername(), action);

            Map<String, Object> answer = new LinkedHashMap<>();
            answer.put("status", "success");
            answer.put("body", body);

            ctx.header("Cache-Control", "private, no-store");
            ctx.json(answer);
        } catch (ApiException e) {
            fail(ctx, e, action);
        }
    }

    /**
     * Answers the gate: takes a code from the authenticator and, if the API accepts it, opens
     * the panel for this session.
     *
     * <p>The body is not forwarded as it arrived. The API endpoint behind this takes an action,
     * and one of its actions removes the authenticator - so the code is pulled out and a new
     * body is built around {@code verify} here. A route that passed the browser's own body on
     * would be a route that lets a page turn 2FA off by asking nicely.
     */
    private static void stepUp(Context ctx) {
        UserSession session = Auth.current(ctx);

        if (!isStaff(session)) {
            deny(ctx);
            return;
        }

        if (Verification.blocksApi(ctx, session)) {
            return;
        }

        String code;

        try {
            code = MAPPER.readTree(ctx.body()).path("code").asText("").replaceAll("[^0-9]", "");
        } catch (Exception e) {
            ctx.status(400).json(Map.of("status", "The code is six digits."));
            return;
        }

        if (code.length() != 6) {
            ctx.status(400).json(Map.of("status", "The code is six digits."));
            return;
        }

        // Digits only by now, so there is nothing in it that could escape the quotes.
        String body = "{\"action\":\"verify\",\"code\":\"" + code + "\"}";

        try {
            App.api.request("POST", "/api/v1/me/2fa", null, body,
                    "application/json", session.getTokens().getAccessToken());

            StaffTwoFactor.accept(session);

            ctx.header("Cache-Control", "private, no-store");
            ctx.json(Map.of("status", "success"));
        } catch (ApiException e) {
            // A wrong code is the caller's business; the API has already logged the attempt.
            fail(ctx, e, "verify");
        }
    }

    /** The browser's query string, flattened: the API takes no repeated parameters. */
    private static Map<String, String> query(Context ctx) {
        Map<String, String> params = new LinkedHashMap<>();

        ctx.queryParamMap().forEach((key, values) -> {
            if (values != null && !values.isEmpty()) {
                params.put(key, values.get(0));
            }
        });

        return params;
    }

    private static void deny(Context ctx) {
        ctx.status(403).json(Map.of("status", "This page is for staff."));
    }

    /**
     * The gate in front of the theme routes and the settings of the site.
     *
     * <p>Returns the session rather than a boolean, because every caller needs the username for
     * the audit line afterwards and re-reading it would be a second chance to get it wrong.
     *
     * @return the session, or null when an answer has already been sent
     */
    static UserSession themeSession(Context ctx) {
        UserSession session = Auth.current(ctx);

        if (!mayManageThemes(session)) {
            // Same answer whether the caller is a player or a nominator: what the site looks
            // like is not information either of them needs about the other.
            ctx.status(403).json(Map.of("status",
                    "This page is for administrators and developers."));
            return null;
        }

        if (Verification.blocksApi(ctx, session) || StaffTwoFactor.blocksApi(ctx, session)) {
            return null;
        }

        return session;
    }

    private static void getThemes(Context ctx) throws IOException {
        UserSession session = themeSession(ctx);

        if (session == null) {
            return;
        }

        Map<String, Object> view = ThemeService.getAdminState();
        // Whether to offer the way to more themes: an administrator would be sent back.
        view.put("marketplace", mayManagePlugins(session));
        ctx.header("Cache-Control", "private, no-store");
        ctx.json(view);
    }

    private static void getThemeImage(Context ctx) throws IOException {
        if (themeSession(ctx) == null) {
            return;
        }

        Path image = ThemeService.installed().image(ctx.pathParam("id"));

        if (image == null) {
            ctx.status(404);
            return;
        }

        String name = image.getFileName().toString();

        // Asked for again each time: an update of the theme replaces the picture under the same address.
        ctx.header("Cache-Control", "private, no-cache");
        ctx.header("X-Content-Type-Options", "nosniff");
        ctx.contentType("image/" + (name.endsWith(".jpg") ? "jpeg" : name.substring(name.lastIndexOf('.') + 1)));
        ctx.result(Files.readAllBytes(image));
    }

    private static void selectTheme(Context ctx) {
        UserSession session = themeSession(ctx);

        if (session == null) {
            return;
        }

        try {
            JsonNode body = MAPPER.readTree(ctx.body());
            String themeId = body.path("id").asText("");

            // The consent travels in the request and is read here. Keeping it in the panel
            // would make it a checkbox that only stops somebody who uses the panel.
            boolean jsConsent = body.path("jsConsent").asBoolean(false);

            ThemeService.activateTheme(themeId, jsConsent, session.getUsername());
            ctx.json(Map.of("status", "success"));
        } catch (IllegalArgumentException e) {
            ctx.status(400).json(Map.of("status", e.getMessage()));
        } catch (Exception e) {
            logger.warn("Staff <{}> could not activate a theme", session.getUsername(), e);
            ctx.status(500).json(Map.of("status", "The theme could not be activated."));
        }
    }

    /** Only for a theme made on this server; the others belong to the marketplace. */
    private static void deleteTheme(Context ctx) {
        UserSession session = themeSession(ctx);

        if (session == null) {
            return;
        }
        if (!AccountRoutes.sameOrigin(ctx)) {
            ctx.status(403).json(Map.of("status", "Cross-site requests are not allowed."));
            return;
        }

        try {
            ThemeService.removeOwn(MAPPER.readTree(ctx.body()).path("id").asText(), session.getUsername());
            ctx.json(Map.of("status", "success"));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            ctx.status(400).json(Map.of("status", "The request is not valid JSON."));
        } catch (IllegalArgumentException e) {
            ctx.status(400).json(Map.of("status", e.getMessage()));
        } catch (IOException e) {
            logger.warn("Staff <{}> could not delete a theme", session.getUsername(), e);
            ctx.status(500).json(Map.of("status", "The theme could not be deleted."));
        }
    }

    private static void resetTheme(Context ctx) {
        UserSession session = themeSession(ctx);

        if (session == null) {
            return;
        }

        ThemeService.deactivateTheme(session.getUsername());
        ctx.json(Map.of("status", "success"));
    }

    // ------------------------------------------------------------------
    // daily challenge (lazer.jar)
    // ------------------------------------------------------------------

    /**
     * The gate for what lives in lazer.jar: the daily challenge, news, changelog, wiki and packs reach every player, which is not for a nominator's
     * bit to reach. lazer.jar is asked with a key of the website's, not with the staff member's token, so this check
     * is the only one standing between a request and lazer.jar - which is why it is the strict one.
     *
     * @return the session, or null when an answer has already been sent
     */
    static UserSession lazerSession(Context ctx) {
        UserSession session = Auth.current(ctx);

        if (!mayManageThemes(session)) {
            ctx.status(403).json(Map.of("status",
                    "Only an administrator or a developer can change this."));
            return null;
        }

        if (Verification.blocksApi(ctx, session) || StaffTwoFactor.blocksApi(ctx, session)) {
            return null;
        }

        if (App.lazer == null || App.env.getLazerApiKey().isBlank()) {
            ctx.status(503).json(Map.of("status",
                    "lazer.jar is not linked: set LAZER_API_URL and LAZER_API_KEY in .env (and the same key in"
                            + " lazer.jar's STAFF_API_KEYS)."));
            return null;
        }

        return session;
    }

    private static void getDaily(Context ctx) {
        if (lazerSession(ctx) == null) {
            return;
        }

        try {
            JsonNode answer = App.lazer.request("GET", "/api/v2/daily-challenge/schedule", Map.of(), null, null,
                    App.env.getLazerApiKey());

            ctx.header("Cache-Control", "private, no-store");
            ctx.json(answer);
        } catch (ApiException e) {
            fail(ctx, e, "daily");
        }
    }

    private static void setDaily(Context ctx) {
        UserSession session = lazerSession(ctx);

        if (session == null) {
            return;
        }

        try {
            JsonNode body = MAPPER.readTree(ctx.body());

            // Only what the form is meant to send travels on; anything else in the request is dropped here.
            Map<String, Object> clean = new LinkedHashMap<>();
            clean.put("date", body.path("date").asText(""));
            clean.put("beatmap_id", body.path("beatmap_id").asInt(0));
            clean.put("ruleset_id", body.path("ruleset_id").asInt(0));
            clean.put("required_mods", mods(body.path("required_mods")));
            clean.put("allowed_mods", mods(body.path("allowed_mods")));

            if ((int) clean.get("beatmap_id") <= 0) {
                ctx.status(400).json(Map.of("status", "Pick a difficulty first."));
                return;
            }

            JsonNode answer = App.lazer.request("PUT", "/api/v2/daily-challenge", Map.of(),
                    MAPPER.writeValueAsString(clean), "application/json", App.env.getLazerApiKey());

            logger.info("Staff <{}> set the daily challenge of {} to beatmap {} (ruleset {})",
                    session.getUsername(), clean.get("date"), clean.get("beatmap_id"), clean.get("ruleset_id"));

            ctx.header("Cache-Control", "private, no-store");
            ctx.json(answer);
        } catch (ApiException e) {
            fail(ctx, e, "daily");
        } catch (Exception e) {
            ctx.status(400).json(Map.of("status", "The request could not be read."));
        }
    }

    private static void removeDaily(Context ctx) {
        UserSession session = lazerSession(ctx);

        if (session == null) {
            return;
        }

        try {
            String date = MAPPER.readTree(ctx.body()).path("date").asText("");

            if (!date.matches("\\d{4}-\\d{2}-\\d{2}")) {
                ctx.status(400).json(Map.of("status", "A date is required."));
                return;
            }

            JsonNode answer = App.lazer.request("DELETE", "/api/v2/daily-challenge", Map.of("date", date), null, null,
                    App.env.getLazerApiKey());

            logger.info("Staff <{}> removed the daily challenge of {}", session.getUsername(), date);

            ctx.header("Cache-Control", "private, no-store");
            ctx.json(answer);
        } catch (ApiException e) {
            fail(ctx, e, "daily");
        } catch (Exception e) {
            ctx.status(400).json(Map.of("status", "The request could not be read."));
        }
    }

    /** A list of mods reduced to acronyms: [{"acronym":"HD"}]. Anything else in the objects is dropped. */
    private static java.util.List<Map<String, String>> mods(JsonNode node) {
        java.util.List<Map<String, String>> list = new java.util.ArrayList<>();

        if (node != null && node.isArray()) {
            for (JsonNode mod : node) {
                String acronym = mod.path("acronym").asText("").toUpperCase();

                if (acronym.matches("[A-Z0-9]{2,3}")) {
                    list.add(Map.of("acronym", acronym));
                }
            }
        }

        return list;
    }

    /**
     * Hands the API's own status and message on, so the panel can show what actually went
     * wrong: a reason too short, a name already taken, a privilege the caller does not have.
     * Those are ordinary answers and not worth a log line; anything else is.
     */
    static void fail(Context ctx, ApiException e, String action) {
        int status = e.getStatus();

        if (status != 400 && status != 401 && status != 403 && status != 404) {
            logger.warn("Panel action <{}> failed with {}: {}", action, status, e.getMessage());
        }

        ctx.status(status).json(Map.of("status", e.getMessage()));
    }
}
