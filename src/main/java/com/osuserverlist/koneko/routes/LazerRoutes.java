package com.osuserverlist.koneko.routes;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.osuserverlist.koneko.App;
import com.osuserverlist.koneko.api.ApiException;
import com.osuserverlist.koneko.auth.Auth;
import com.osuserverlist.koneko.auth.UserSession;
import com.osuserverlist.koneko.auth.Verification;

import io.javalin.config.JavalinConfig;
import io.javalin.http.Context;

/**
 * The part of the site fed by lazer.jar.
 *
 * <p>lazer.jar is a server of its own, separate from bancho.jar, so it has its own client ({@link App#lazer}), its own
 * setting ({@code LAZER_API_URL}) and its own routes here. Nothing on these routes touches bancho.jar, and when
 * lazer.jar is not linked every route answers {@code {"enabled": false}} so the pages simply leave the lazer cards out.
 *
 * <p>The browser never talks to lazer.jar directly and never gets its raw answers: this class asks for the few public
 * profile reads it needs and hands the page a small, flat shape. Free text from players (the about-me page) goes out as
 * plain text, never as HTML.
 */
public final class LazerRoutes {

    private static final Logger logger = LoggerFactory.getLogger("LazerRoutes");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** How the ruleset numbers of this site (plain 0-3, +4 relax, 8 autopilot) are spelled to lazer.jar. */
    private static final String[] MODE_NAMES = { "osu", "taiko", "fruits", "mania", "rx", "rx!taiko", "rx!catch", "rx!mania", "ap" };

    /** jarsu has two downloads. Both files are in every release, so these addresses always lead to the newest one. */
    private static final String CLIENT_RELEASES = "https://github.com/OpenBancho/jarsu/releases/latest";

    private LazerRoutes() {
    }

    public static void register(JavalinConfig config) {
        config.routes.get("/data/lazer/status", LazerRoutes::status);
        config.routes.get("/data/lazer/client", LazerRoutes::client);
        config.routes.get("/data/lazer/profile/{id}", LazerRoutes::profile);
        config.routes.get("/data/lazer/favourites", LazerRoutes::myFavourites);
        config.routes.post("/data/lazer/beatmapsets/{setId}/favourite", LazerRoutes::toggleFavourite);
        config.routes.put("/data/lazer/score-pins/{scoreId}", ctx -> scorePin(ctx, "PUT"));
        config.routes.delete("/data/lazer/score-pins/{scoreId}", ctx -> scorePin(ctx, "DELETE"));
        config.routes.get("/data/lazer/notifications", LazerRoutes::notifications);
        config.routes.post("/data/lazer/notifications/mark-read", LazerRoutes::markNotificationsRead);
    }

    private static void notifications(Context ctx) {
        UserSession session = requireLazerUser(ctx, false);
        if (session == null) {
            return;
        }
        try {
            JsonNode body = App.lazer.request("GET", "/api/v2/notifications", Map.of(), null, null,
                    App.env.getLazerApiKey(), Map.of("X-Acting-User", String.valueOf(session.getUserId())));
            ctx.header("Cache-Control", "private, no-store");
            ctx.json(body);
        } catch (ApiException e) {
            failActing(ctx, e, "notifications");
        }
    }

    private static void markNotificationsRead(Context ctx) {
        UserSession session = requireLazerUser(ctx, false);
        if (session == null) {
            return;
        }
        try {
            JsonNode body = App.lazer.request("POST", "/api/v2/notifications/mark-read", Map.of(),
                    ctx.body(), "application/json",
                    App.env.getLazerApiKey(), Map.of("X-Acting-User", String.valueOf(session.getUserId())));
            ctx.header("Cache-Control", "private, no-store");
            ctx.json(body);
        } catch (ApiException e) {
            failActing(ctx, e, "notifications/mark-read");
        }
    }

    static String validFavouriteAction(String action) {
        if ("favourite".equals(action) || "unfavourite".equals(action)) {
            return action;
        }
        return null;
    }

    static boolean isNumericId(String value, int maxLen) {
        return value != null && value.matches("\\d{1," + maxLen + "}");
    }

    private static UserSession requireLazerUser(Context ctx, boolean requireVerified) {
        if (App.lazer == null || App.env.getLazerApiKey().isBlank()) {
            ctx.status(503).json(Map.of("status", "lazer.jar is not configured."));
            return null;
        }
        UserSession session = Auth.current(ctx);
        if (session == null) {
            ctx.status(401).json(Map.of("status", "Log in to do this."));
            return null;
        }
        if (requireVerified && Verification.blocksApi(ctx, session)) {
            return null;
        }
        return session;
    }

    private static void myFavourites(Context ctx) {
        UserSession session = requireLazerUser(ctx, false);
        if (session == null) {
            return;
        }
        try {
            JsonNode body = App.lazer.request("GET", "/api/v2/me/beatmapset-favourites", Map.of(), null, null,
                    App.env.getLazerApiKey(), Map.of("X-Acting-User", String.valueOf(session.getUserId())));
            ctx.header("Cache-Control", "private, no-store");
            ctx.json(body);
        } catch (ApiException e) {
            failActing(ctx, e, "favourites");
        }
    }

    private static void toggleFavourite(Context ctx) {
        UserSession session = requireLazerUser(ctx, true);
        if (session == null) {
            return;
        }
        String setId = ctx.pathParam("setId");
        if (!isNumericId(setId, 10)) {
            ctx.status(400).json(Map.of("status", "Invalid beatmapset id."));
            return;
        }
        String action = null;
        try {
            String raw = ctx.body();
            if (raw != null && !raw.isBlank()) {
                action = MAPPER.readTree(raw).path("action").asText(null);
            }
        } catch (Exception ignored) {
            // fall back to form/query param
        }
        if (action == null) {
            action = ctx.formParam("action");
        }
        if (action == null) {
            action = ctx.queryParam("action");
        }
        action = validFavouriteAction(action);
        if (action == null) {
            ctx.status(400).json(Map.of("status", "action must be favourite or unfavourite."));
            return;
        }
        try {
            JsonNode body = App.lazer.request("POST", "/api/v2/beatmapsets/" + setId + "/favourites",
                    Map.of("action", action), "action=" + action, "application/x-www-form-urlencoded",
                    App.env.getLazerApiKey(), Map.of("X-Acting-User", String.valueOf(session.getUserId())));
            ctx.header("Cache-Control", "private, no-store");
            ctx.json(body);
        } catch (ApiException e) {
            failActing(ctx, e, "favourite");
        }
    }

    private static void scorePin(Context ctx, String method) {
        UserSession session = requireLazerUser(ctx, true);
        if (session == null) {
            return;
        }
        String scoreId = ctx.pathParam("scoreId");
        if (!isNumericId(scoreId, 18)) {
            ctx.status(400).json(Map.of("status", "Invalid score id."));
            return;
        }
        try {
            JsonNode body = App.lazer.request(method, "/api/v2/score-pins/" + scoreId, Map.of(), null, null,
                    App.env.getLazerApiKey(), Map.of("X-Acting-User", String.valueOf(session.getUserId())));
            ctx.header("Cache-Control", "private, no-store");
            ctx.json(body);
        } catch (ApiException e) {
            failActing(ctx, e, "score-pin");
        }
    }

    private static void failActing(Context ctx, ApiException e, String label) {
        int status = e.getStatus() < 400 ? 502 : e.getStatus();
        if (status >= 500) {
            logger.warn("lazer.jar {} failed with {}: {}", label, status, e.getMessage());
        }
        ctx.header("Cache-Control", "private, no-store");
        ctx.status(status).json(Map.of("status", String.valueOf(e.getMessage())));
    }

    private static void status(Context ctx) {
        ctx.header("Cache-Control", "public, max-age=60");
        ctx.json(Map.of("enabled", App.lazer != null));
    }

    /** The client a player of this server needs. lazer.jar is asked, so switching its CLIENT_MODE is enough to change it. */
    private static void client(Context ctx) {
        if (App.lazer == null) {
            ctx.json(Map.of("enabled", false));
            return;
        }

        try {
            Map<String, Object> client = clientFor(App.lazer.get("/api/v2", Map.of()));
            ctx.header("Cache-Control", "public, max-age=60");
            ctx.json(client);
        } catch (ApiException e) {
            // No guess: a player with the wrong client cannot log in and would not know why.
            logger.warn("lazer.jar did not say which client it needs: {}", e.getMessage());
            ctx.header("Cache-Control", "no-store");
            ctx.status(502).json(Map.of("status", "lazer.jar could not be reached."));
        }
    }

    /** A server that reports no mode does not use the anticheat; jarsu itself reads the answer the same way. */
    static Map<String, Object> clientFor(JsonNode info) {
        boolean anticheat = "strict".equalsIgnoreCase(info.path("client_mode").asText(""));
        String file = anticheat ? "win-x64-jarsu-anticheat.zip" : "win-x64-jarsu.zip";
        return Map.of("enabled", true, "anticheat", anticheat, "file", file, "url", CLIENT_RELEASES + "/download/" + file);
    }

    private static void profile(Context ctx) {
        Map<String, Object> out = new LinkedHashMap<>();

        if (App.lazer == null) {
            out.put("enabled", false);
            ctx.json(out);
            return;
        }

        String id = ctx.pathParam("id");

        if (!id.matches("\\d{1,9}")) {
            ctx.status(400).json(Map.of("status", "Invalid player id."));
            return;
        }

        int modeId = 0;

        try {
            modeId = Math.max(0, Math.min(Integer.parseInt(ctx.queryParam("mode")), MODE_NAMES.length - 1));
        } catch (NumberFormatException ignored) {
            // no or unreadable mode: plain osu!
        }

        String mode = MODE_NAMES[modeId];
        out.put("enabled", true);

        // The user card carries the about-me page and the beatmap counters. A 404 means lazer.jar does not know the
        // player; the other cards are then pointless.
        try {
            JsonNode user = App.lazer.get("/api/v2/users/" + id + "/" + mode, Map.of());
            out.put("found", true);
            String page = text(user.path("page").path("raw"));
            out.put("page", page);
            out.put("page_html", page == null ? "" : com.osuserverlist.koneko.docs.Markdown.render(page));
            out.put("counts", counts(user));
        } catch (ApiException e) {
            if (e.getStatus() == 404) {
                out.put("found", false);
                ctx.header("Cache-Control", "public, max-age=30");
                ctx.json(out);
                return;
            }

            logger.warn("lazer.jar profile of {} unavailable: {}", id, e.getMessage());
            out.put("found", false);
            out.put("error", "lazer.jar could not be reached.");
            ctx.status(502).json(out);
            return;
        }

        out.put("pinned", pinned(id, mode));
        out.put("activity", activity(id));

        ctx.header("Cache-Control", "public, max-age=30");
        ctx.json(out);
    }

    private static Map<String, Object> counts(JsonNode user) {
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("favourites", user.path("favourite_beatmapset_count").asInt(0));
        counts.put("ranked", user.path("ranked_beatmapset_count").asInt(0));
        counts.put("loved", user.path("loved_beatmapset_count").asInt(0));
        counts.put("pending", user.path("pending_beatmapset_count").asInt(0));
        counts.put("graveyard", user.path("graveyard_beatmapset_count").asInt(0));
        counts.put("comments", user.path("comments_count").asInt(0));
        return counts;
    }

    private static List<Map<String, Object>> pinned(String id, String mode) {
        List<Map<String, Object>> list = new ArrayList<>();

        try {
            JsonNode scores = App.lazer.get("/api/v2/users/" + id + "/scores/pinned",
                    Map.of("mode", mode, "limit", "10"));

            for (JsonNode s : scores) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", s.path("id").asLong());
                row.put("rank", s.path("rank").asText(""));
                row.put("pp", s.path("pp").isNumber() ? s.path("pp").asDouble() : null);
                row.put("accuracy", s.path("accuracy").asDouble(0));
                row.put("max_combo", s.path("max_combo").asInt(0));
                row.put("total_score", s.path("total_score").asLong(0));
                row.put("ended_at", text(s.path("ended_at")));
                row.put("has_replay", s.path("has_replay").asBoolean(false));
                row.put("set_id", s.path("beatmapset").path("id").asInt(0));
                row.put("artist", s.path("beatmapset").path("artist").asText(""));
                row.put("title", s.path("beatmapset").path("title").asText(""));
                row.put("version", s.path("beatmap").path("version").asText(""));
                row.put("stars", s.path("beatmap").path("difficulty_rating").asDouble(0));

                List<String> mods = new ArrayList<>();

                for (JsonNode m : s.path("mods")) {
                    String acronym = m.path("acronym").asText("");

                    if (!acronym.isBlank()) {
                        mods.add(acronym);
                    }
                }

                row.put("mods", mods);
                list.add(row);
            }
        } catch (ApiException e) {
            logger.debug("lazer.jar pinned scores of {} unavailable: {}", id, e.getMessage());
        }

        return list;
    }

    private static List<Map<String, Object>> activity(String id) {
        List<Map<String, Object>> list = new ArrayList<>();

        try {
            JsonNode events = App.lazer.get("/api/v2/users/" + id + "/recent_activity", Map.of("limit", "10"));

            for (JsonNode e : events) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", e.path("id").asLong());
                row.put("type", e.path("type").asText(""));
                row.put("created_at", text(e.path("created_at")));
                row.put("grade", e.path("scoreRank").asText(""));
                row.put("position", e.path("rank").asInt(0));
                row.put("mode", e.path("mode").asText(""));
                row.put("title", e.path("beatmap").path("title").asText(e.path("achievement").path("name").asText("")));
                row.put("beatmap_url", e.path("beatmap").path("url").asText(""));
                list.add(row);
            }
        } catch (ApiException e) {
            logger.debug("lazer.jar activity of {} unavailable: {}", id, e.getMessage());
        }

        return list;
    }

    private static String text(JsonNode node) {
        return node == null || node.isMissingNode() || node.isNull() ? null : node.asText();
    }
}
