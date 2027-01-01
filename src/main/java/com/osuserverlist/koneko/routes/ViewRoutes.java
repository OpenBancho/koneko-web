package com.osuserverlist.koneko.routes;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

import com.osuserverlist.koneko.App;
import com.osuserverlist.koneko.api.ApiException;
import com.osuserverlist.koneko.auth.Auth;
import com.osuserverlist.koneko.auth.StaffTwoFactor;
import com.osuserverlist.koneko.auth.UserSession;
import com.osuserverlist.koneko.auth.Verification;
import com.osuserverlist.koneko.plugin.PageAccess;
import com.osuserverlist.koneko.vue.KonekoVue;

import io.javalin.config.JavalinConfig;
import io.javalin.http.Context;
import io.javalin.http.Handler;

/**
 * The pages. Every one of them is a single Vue component, so the routing table
 * stays a table and all markup lives in the .vue files.
 *
 * <p>Every page except the verification page itself goes through
 * {@link Verification}: an account that registered on the website but has never logged into
 * the game is sent to {@code /verify} whatever it asks for. The check is per route rather than
 * one filter in front of everything, so which pages are open is readable from this table
 * instead of from a list of exceptions somewhere else.
 */
public final class ViewRoutes {

    private ViewRoutes() {
    }

    public static void register(JavalinConfig config) {
        config.routes.get("/", page("home-view"));
        config.routes.get("/login", page("login-view"));

        // A closed server answers a plain 404 instead of a form nothing will accept.
        Handler registerPage = page("register-view");
        config.routes.get("/register", ctx -> {
            if (!App.site.getServer().isRegistration()) {
                throw new io.javalin.http.NotFoundResponse();
            }
            registerPage.handle(ctx);
        });

        // The one page an unverified account may open, and the only one that is not gated:
        // this is where the gate explains itself.
        Handler verifyPage = KonekoVue.component("verify-view");

        config.routes.get(Verification.PATH, ctx -> verify(ctx, verifyPage));

        config.routes.get("/u/{identifier}", profilePage());
        config.routes.get("/users/{identifier}", ViewRoutes::redirectUser);
        // Watching a player live; the same visibility rule as the profile it is opened from.
        config.routes.get("/spectate/{identifier}", spectatePage());
        config.routes.get("/leaderboard", page("leaderboard-view"));
        config.routes.get("/leaderboard/countries", page("country-ranking-view"));
        config.routes.get("/leaderboard/clans", page("clan-ranking-view"));
        config.routes.get("/leaderboard/top-plays", page("top-plays-view"));
        config.routes.get("/clans", ctx -> ctx.redirect("/leaderboard/clans"));
        config.routes.get("/clans/{id}", page("clan-view"));
        config.routes.get("/clan", memberPage("my-clan-view"));
        config.routes.get("/groups/{id}", page("group-view"));
        config.routes.get("/tournaments", page("tournaments-view"));
        config.routes.get("/tournaments/{id}", page("tournament-view"));
        config.routes.get("/tournaments/cup/{id}", page("cup-view"));
        config.routes.get("/tournaments/overlay/{id}", page("cup-overlay-view"));
        config.routes.get("/matches", page("matches-view"));
        config.routes.get("/matches/{id}", page("match-view"));

        // All of these are written and stored in lazer.jar, so without one there are no such pages.
        if (App.lazer != null) {
            config.routes.get("/leaderboard/daily", page("daily-ranking-view"));
            config.routes.get("/news", page("news-view"));
            config.routes.get("/news/{slug}", newsPostPage());
            config.routes.get("/changelog", page("changelog-view"));
            config.routes.get("/wiki", page("wiki-view"));
            config.routes.get("/wiki/<path>", page("wiki-view"));
            config.routes.get("/packs", page("packs-view"));
            config.routes.get("/packs/{tag}", page("pack-view"));
        }

        config.routes.get("/connect", page("connect-view"));
        config.routes.get("/how-to-connect", ctx -> ctx.redirect("/connect"));
        // Open to everybody, including an account that is restricted: it is
        // the page that explains what a restriction is.
        config.routes.get("/restrictions", KonekoVue.component("restrictions-view"));
        // Redeeming a password reset link staff handed out. Ungated for the same reason the
        // login form is: whoever opens it cannot log in, which is why they were given a link.
        config.routes.get("/reset-password", KonekoVue.component("reset-password-view"));
        // "Forgot password" in the lazer client opens this address.
        config.routes.get("/home/password-reset", ctx -> ctx.redirect("/login?forgot"));
        // The link of a verification mail. Whoever opens it may be on another device, without a session.
        config.routes.get("/verify-email", KonekoVue.component("verify-email-view"));
        // Where the game client sends a player whose account asks for a code: the client opens
        // it by itself and the person looking at it is, by definition, not logged in anywhere -
        // so this one is ungated too. The client hash in the address is what identifies the
        // login being answered, and a code from the authenticator is what settles it.
        config.routes.get("/verify-client", KonekoVue.component("verify-client-view"));

        config.routes.get("/beatmaps", page("beatmaps-view"));
        config.routes.get("/beatmaps/{mapId}", ViewRoutes::redirectBeatmap);
        config.routes.get("/b/{mapId}", ViewRoutes::redirectBeatmap);
        config.routes.get("/s/{setId}", ViewRoutes::redirectBeatmapset);
        config.routes.get("/beatmapsets/{setId}", beatmapsetPage());
        // Not in the navigation: reached through the search box in the bar.
        config.routes.get("/players", page("players-view"));
        config.routes.get("/scores/{scoreId}", scorePage());

        // Only renders forms; what may actually be changed is decided by the
        // API when the form is submitted.
        config.routes.get("/settings", page("settings-view"));

        // Followers, following and the mutual ones. Personal, so a visitor
        // without a session is sent to the login form first, the way /me sends them.
        config.routes.get("/followers", memberPage("friends-view"));

        // The address this page had as "friends": old links keep working.
        config.routes.get("/friends", ctx -> ctx.redirect("/followers"));

        // Convenience route so the navigation bar can link to a profile
        // without knowing the id up front.
        config.routes.get("/me", ctx -> {
            UserSession session = Auth.current(ctx);

            if (session == null) {
                ctx.redirect("/login");
                return;
            }

            if (Verification.blocksPage(ctx)) {
                return;
            }

            ctx.redirect("/u/" + session.getUserId());
        });

        // The staff panel. Which sections a page actually shows is decided by the
        // API; these routes only keep the pages away from players entirely.
        // Every panel address serves the same component, which reads the path and
        // renders the section that belongs to it. These routes still exist so a
        // typed or bookmarked address is checked for staff rights before anything
        // is served, and so an unknown /admin path is still a 404.
        Handler panel = staffPage("admin-panel-view");

        config.routes.get("/admin", panel);
        // Narrower than the rest: the theme engine has no API behind it to authorise the
        // call a second time, so the page is gated on the same bits the routes are.
        config.routes.get("/admin/site", limitedPage(AdminRoutes::mayManageThemes));
        config.routes.get("/admin/settings", limitedPage(AdminRoutes::mayManageThemes));
        config.routes.get("/admin/themes", limitedPage(AdminRoutes::mayManageThemes));
        config.routes.get("/admin/marketplace", limitedPage(AdminRoutes::mayManagePlugins));
        config.routes.get("/admin/backups", limitedPage(AdminRoutes::mayManagePlugins));
        // Same audience as the themes: the daily challenge is chosen for every player at once.
        config.routes.get("/admin/daily", limitedPage(AdminRoutes::mayManageThemes));
        config.routes.get("/admin/content", limitedPage(AdminRoutes::mayManageThemes));
        config.routes.get("/admin/requests", panel);
        config.routes.get("/admin/appeals", panel);
        config.routes.get("/admin/wipes", panel);
        config.routes.get("/admin/players", panel);
        config.routes.get("/admin/players/{userId}", panel);
        // Where the players were before, for bookmarks.
        config.routes.get("/admin/moderation", ctx -> ctx.redirect("/admin/players"));
        config.routes.get("/admin/moderation/{userId}", ctx ->
                ctx.redirect("/admin/players/" + ctx.pathParam("userId").replaceAll("\\D", "")));
        config.routes.get("/admin/groups", panel);
        config.routes.get("/admin/pools", panel);
        config.routes.get("/admin/tournaments", panel);
        config.routes.get("/admin/logs", panel);
        config.routes.get("/admin/chat", panel);
        config.routes.get("/admin/performance", panel);
        config.routes.get("/admin/server", panel);

        // The staff gate, and the one panel address it does not guard - the same arrangement
        // /verify has with the verification gate: this is the page that explains itself.
        Handler staffGate = KonekoVue.component("admin-verify-view");

        config.routes.get(StaffTwoFactor.PATH, ctx -> adminVerify(ctx, staffGate));

        // Unknown pages render inside the same shell instead of a bare Jetty
        // error page.
        config.routes.get(KonekoVue.SHARED_PATH + "{version}", KonekoVue::serveShared);
        config.routes.error(404, "html", KonekoVue.component("not-found-view", 404));
    }

    /**
     * An ordinary page: rendered for everyone, except an account that still owes the server an
     * in-game login.
     *
     * <p>Visitors who are not logged in are not affected. Being unverified is a property of an
     * account, and someone browsing without one simply sees the public site.
     */
    private static Handler page(String component) {
        Handler rendered = KonekoVue.component(component);

        return ctx -> {
            if (Verification.blocksPage(ctx) || PageAccess.blocks(ctx)) {
                return;
            }

            rendered.handle(ctx);
        };
    }

    /** A page about the visitor's own account: without a session it leads to the login form, the way /me does. */
    private static Handler memberPage(String component) {
        Handler rendered = page(component);

        return ctx -> {
            if (Auth.current(ctx) == null) {
                ctx.redirect("/login");
                return;
            }

            rendered.handle(ctx);
        };
    }

    /**
     * A profile.
     *
     * <p>A restricted account is hidden from the whole public site, its own page included, so
     * this asks the API whether the account behind the address may be shown to whoever is
     * asking before rendering anything. When it may not, the not-found page is served with a
     * real {@code 404} rather than a profile that would fill itself with errors, and the answer
     * is the same one an address nobody ever registered gets: nothing here says whether the
     * account exists.
     *
     * <p>Staff are the exception, and they get the page. The decision is the API's; this only
     * carries the session's token over to it, because the browser has no token of its own.
     */
    static String userRedirectTarget(String identifier) {
        if (identifier == null || identifier.isBlank() || identifier.contains("/") || identifier.contains("\\")) {
            return null;
        }
        return "/u/" + java.net.URLEncoder.encode(identifier, java.nio.charset.StandardCharsets.UTF_8)
                .replace("+", "%20");
    }

    static String beatmapsetRedirectTarget(String setId) {
        return setId != null && setId.matches("\\d{1,10}") ? "/beatmapsets/" + setId : null;
    }

    static String beatmapRedirectTarget(com.fasterxml.jackson.databind.JsonNode mapResponse, String mapId) {
        long setId = mapResponse == null ? 0 : mapResponse.path("map").path("set_id").asLong(0);
        if (setId <= 0 || mapId == null || !mapId.matches("\\d{1,10}")) {
            return null;
        }
        return "/beatmapsets/" + setId + "#" + mapId;
    }

    private static void redirectUser(Context ctx) throws Exception {
        String target = userRedirectTarget(ctx.pathParam("identifier"));
        if (target == null) {
            KonekoVue.component("not-found-view", 404).handle(ctx);
            return;
        }
        ctx.redirect(target);
    }

    private static void redirectBeatmapset(Context ctx) throws Exception {
        String target = beatmapsetRedirectTarget(ctx.pathParam("setId"));
        if (target == null) {
            KonekoVue.component("not-found-view", 404).handle(ctx);
            return;
        }
        ctx.redirect(target);
    }

    private static void redirectBeatmap(Context ctx) throws Exception {
        String mapId = ctx.pathParam("mapId");
        if (!mapId.matches("\\d{1,10}")) {
            KonekoVue.component("not-found-view", 404).handle(ctx);
            return;
        }
        try {
            com.fasterxml.jackson.databind.JsonNode body = App.api.get("/api/v1/get_map_info", Map.of("id", mapId));
            String target = beatmapRedirectTarget(body, mapId);
            if (target != null) {
                ctx.redirect(target);
                return;
            }
        } catch (ApiException ignored) {
            // fall through to 404
        }
        KonekoVue.component("not-found-view", 404).handle(ctx);
    }

    private static Handler beatmapsetPage() {
        Handler rendered = KonekoVue.component("beatmapset-view");
        return ctx -> {
            if (Verification.blocksPage(ctx) || PageAccess.blocks(ctx)) {
                return;
            }
            if (!"1".equals(ctx.header(KonekoVue.TURBO_HEADER))) {
                String setId = ctx.pathParam("setId");
                if (setId.matches("\\d{1,10}")) {
                    try {
                        com.fasterxml.jackson.databind.JsonNode set = App.api.get("/api/v1/get_beatmapset",
                                Map.of("id", setId)).path("beatmapset");
                        String title = set.path("artist").asText("") + " - " + set.path("title").asText("");
                        if (!title.equals(" - ")) {
                            String desc = "Mapped by " + set.path("creator").asText("") + " \u00b7 "
                                    + set.path("difficulty_count").asInt(0) + " difficulties";
                            KonekoVue.setMeta(ctx, title, desc, "/img/cover/" + setId + "/cover.webp", "music.song");
                        }
                    } catch (ApiException ignored) {
                        // fallback to site defaults
                    }
                }
            }
            rendered.handle(ctx);
        };
    }

    private static Handler scorePage() {
        Handler rendered = KonekoVue.component("score-view");
        return ctx -> {
            if (Verification.blocksPage(ctx) || PageAccess.blocks(ctx)) {
                return;
            }
            if (!"1".equals(ctx.header(KonekoVue.TURBO_HEADER))) {
                String scoreId = ctx.pathParam("scoreId");
                if (scoreId.matches("\\d{1,18}")) {
                    try {
                        com.fasterxml.jackson.databind.JsonNode score = App.api.get("/api/v1/get_score_details",
                                Map.of("id", scoreId)).path("score");
                        String player = score.path("player").path("name").asText("");
                        com.fasterxml.jackson.databind.JsonNode map = score.path("beatmap");
                        if (!player.isBlank() && !map.isMissingNode()) {
                            String title = player + " on " + map.path("artist").asText("") + " - "
                                    + map.path("title").asText("") + " [" + map.path("version").asText("") + "]";
                            String desc = String.format("%s \u00b7 %.2f%% \u00b7 %.0fpp \u00b7 %dx",
                                    score.path("grade").asText(""), score.path("acc").asDouble(0) * 100.0,
                                    score.path("pp").asDouble(0), score.path("max_combo").asInt(0));
                            long setId = map.path("set_id").asLong(0);
                            String img = setId > 0 ? "/img/cover/" + setId + "/cover.webp" : "";
                            KonekoVue.setMeta(ctx, title, desc, img, "article");
                        }
                    } catch (ApiException ignored) {
                        // fallback to site defaults
                    }
                }
            }
            rendered.handle(ctx);
        };
    }

    private static Handler newsPostPage() {
        Handler rendered = KonekoVue.component("news-post-view");
        return ctx -> {
            if (Verification.blocksPage(ctx) || PageAccess.blocks(ctx)) {
                return;
            }
            if (!"1".equals(ctx.header(KonekoVue.TURBO_HEADER)) && App.lazer != null) {
                String path = ContentRoutes.itemPath("news", ctx.pathParam("slug"));
                if (path != null) {
                    try {
                        com.fasterxml.jackson.databind.JsonNode post = App.lazer.get(path, Map.of());
                        String title = post.path("title").asText("");
                        if (!title.isBlank()) {
                            String desc = post.path("preview").asText(post.path("author").asText(""));
                            String img = post.path("first_image").asText("");
                            KonekoVue.setMeta(ctx, title, desc, img, "article");
                        }
                    } catch (ApiException ignored) {
                        // fallback to site defaults
                    }
                }
            }
            rendered.handle(ctx);
        };
    }

    private static Handler profilePage() {
        Handler page = KonekoVue.component("profile-view");
        Handler missing = KonekoVue.component("not-found-view", 404);

        return ctx -> {
            if (Verification.blocksPage(ctx) || PageAccess.blocks(ctx)) {
                return;
            }

            if (visibleProfile(ctx, ctx.pathParam("identifier"))) {
                page.handle(ctx);
                return;
            }

            missing.handle(ctx);
        };
    }

    /**
     * Whether the API is willing to describe this player to this visitor.
     *
     * <p>Only a {@code 404} is taken as an answer about the account. Anything else means the
     * API is having a bad moment, and a page that would have rendered is not turned into a
     * not-found because of it: the profile is served and its own error handling takes over.
     */
    /** The live spectator page of one player, by id. Hidden exactly when the profile is. */
    private static Handler spectatePage() {
        Handler page = KonekoVue.component("spectate-view");
        Handler missing = KonekoVue.component("not-found-view", 404);

        return ctx -> {
            if (Verification.blocksPage(ctx) || PageAccess.blocks(ctx)) {
                return;
            }

            String id = ctx.pathParam("identifier");

            if (id.matches("[0-9]{1,10}") && visibleProfile(ctx, id)) {
                page.handle(ctx);
                return;
            }

            missing.handle(ctx);
        };
    }

    private static boolean visibleProfile(Context ctx, String identifier) {
        if (identifier == null || identifier.isBlank()) {
            return false;
        }

        Map<String, String> query = new LinkedHashMap<>();

        // A numeric segment is an id, anything else a name, the way the API expects it.
        query.put(identifier.matches("[0-9]+") ? "id" : "name", identifier);
        // Only asking whether it may be seen at all; the page fetches the rest itself.
        query.put("scope", "info");

        UserSession session = Auth.current(ctx);

        try {
            com.fasterxml.jackson.databind.JsonNode details = session == null
                    ? App.api.get("/api/v1/get_player_details", query)
                    : App.api.getAuthed("/api/v1/get_player_details", query,
                            session.getTokens().getAccessToken());

            if (!"1".equals(ctx.header(KonekoVue.TURBO_HEADER))) {
                com.fasterxml.jackson.databind.JsonNode info = details.path("player").path("info");
                String name = info.path("name").asText("");
                if (!name.isBlank()) {
                    long userId = info.path("id").asLong(0);
                    String country = info.path("country").asText("");
                    String desc = country.isBlank() ? "Player profile" : "Player from " + country.toUpperCase();
                    String img = userId > 0 ? "https://a." + App.env.getDomain() + "/" + userId : "";
                    KonekoVue.setMeta(ctx, name, desc, img, "profile");
                }
            }

            return true;
        } catch (ApiException e) {
            return e.getStatus() != 404;
        }
    }

    /**
     * The verification page.
     *
     * <p>Only reachable while it is needed: a visitor with no session is sent to the login
     * form, and an account that has already logged into the game is sent to its profile, so
     * the page cannot be bookmarked into a dead end. It also re-checks with the API on every
     * load, which is what makes the redirect happen by itself once the player connects.
     */
    private static void verify(Context ctx, Handler page) throws Exception {
        UserSession session = Auth.current(ctx);

        if (session == null) {
            ctx.redirect("/login");
            return;
        }

        if (Verification.verified(session)) {
            ctx.redirect("/u/" + session.getUserId());
            return;
        }

        page.handle(ctx);
    }

    /**
     * A page only staff may open.
     *
     * <p>A visitor who is not logged in is sent to the login form, because that is probably what
     * they need. A logged in player is sent home instead of being told a staff panel exists.
     *
     * <p>This only decides whether the shell is rendered. The data behind it is fetched
     * separately and authorised again by the API, so a hand written URL gets an empty page at
     * worst, never someone else's data.
     */
    private static Handler staffPage(String component) {
        Handler page = KonekoVue.component(component);

        return ctx -> {
            UserSession session = Auth.current(ctx);

            if (session == null) {
                ctx.redirect("/login");
                return;
            }

            // Checked before the staff bits, because an unverified account has no business
            // reaching the panel even if someone handed it a moderator bit early.
            if (Verification.blocksPage(ctx)) {
                return;
            }

            if (!AdminRoutes.isStaff(session)) {
                ctx.redirect("/");
                return;
            }

            // The staff bits say who this account is; the code says it is really them at this
            // browser. The panel wants both.
            if (StaffTwoFactor.blocksPage(ctx, session)) {
                return;
            }

            page.handle(ctx);
        };
    }

    /**
     * A page of the panel that not all staff may open, such as the themes or the marketplace.
     *
     * <p>Wraps the ordinary staff page and adds the narrower check on top, so a moderator or a
     * nominator who types the address goes back to the panel rather than reaching a page whose
     * every button would answer 403.
     */
    private static Handler limitedPage(Predicate<UserSession> allowed) {
        Handler page = staffPage("admin-panel-view");

        return ctx -> {
            UserSession session = Auth.current(ctx);

            if (session != null && AdminRoutes.isStaff(session)
                    && !allowed.test(session)) {
                ctx.redirect("/admin");
                return;
            }

            page.handle(ctx);
        };
    }

    /**
     * The staff gate.
     *
     * <p>Reachable only while it is needed, the way the verification page is: a visitor with no
     * session goes to the login form, a player who is not staff goes home rather than being told
     * a panel exists, and a session that has already answered a code is sent on to the panel so
     * the page cannot be sat on as a dead end.
     */
    private static void adminVerify(Context ctx, Handler page) throws Exception {
        UserSession session = Auth.current(ctx);

        if (session == null) {
            ctx.redirect("/login");
            return;
        }

        if (Verification.blocksPage(ctx)) {
            return;
        }

        if (!AdminRoutes.isStaff(session)) {
            ctx.redirect("/");
            return;
        }

        if (StaffTwoFactor.satisfied(session)) {
            ctx.redirect("/admin");
            return;
        }

        page.handle(ctx);
    }
}
