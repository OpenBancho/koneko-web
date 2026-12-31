package com.osuserverlist.koneko.routes;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.osuserverlist.koneko.App;
import com.osuserverlist.koneko.api.ApiException;
import com.osuserverlist.koneko.auth.Auth;
import com.osuserverlist.koneko.auth.UserSession;
import com.osuserverlist.koneko.auth.Verification;
import com.osuserverlist.koneko.docs.Markdown;

import io.javalin.config.JavalinConfig;
import io.javalin.http.Context;

/**
 * News, changelog, wiki, beatmap packs, comments and the daily challenge.
 *
 * <p>All of it lives in lazer.jar, where the game reads the same things, so a post is written once and shows up in both
 * places. Documents are Markdown written by staff; they are rendered here, by the renderer that escapes everything it
 * does not know, and reach the page as finished HTML. Comments are written by players and stay plain text.
 *
 * <p>Writing uses the website's own key for lazer.jar. For content the staff gate of {@link AdminRoutes} stands in
 * front of it; for comments the player's id travels along, and lazer.jar applies that player's rights.
 */
public final class ContentRoutes {

    private static final Logger logger = LoggerFactory.getLogger("ContentRoutes");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** The site is in English; lazer.jar falls back to English for the game as well. */
    private static final String LOCALE = "en";

    /** Where a kind of content is listed and written, and where one piece of it lives. */
    private static final Map<String, String> KINDS = Map.of(
            "news", "/api/v2/news",
            "changelog", "/api/v2/changelog",
            "wiki", "/api/v2/wiki",
            "packs", "/api/v2/beatmaps/packs");

    private ContentRoutes() {
    }

    public static void register(JavalinConfig config) {
        config.routes.get("/data/lazer/news", ctx -> forward(ctx, "/api/v2/news", "year", "page", "limit"));
        config.routes.get("/data/lazer/news/{id}", ctx -> document(ctx, "news", ctx.pathParam("id"), "content"));
        config.routes.get("/data/lazer/changelog", ctx -> forward(ctx, "/api/v2/changelog", "stream", "limit"));
        config.routes.get("/data/lazer/wiki", ctx -> forward(ctx, "/api/v2/wiki/" + LOCALE));
        config.routes.get("/data/lazer/wiki/<id>", ctx -> document(ctx, "wiki", ctx.pathParam("id"), "markdown"));
        config.routes.get("/data/lazer/packs", ctx -> forward(ctx, "/api/v2/beatmaps/packs", "type"));
        config.routes.get("/data/lazer/charts/{mode}", ctx -> {
            String mode = ctx.pathParam("mode").matches("osu|taiko|fruits|mania") ? ctx.pathParam("mode") : "osu";
            forward(ctx, "/api/v2/rankings/" + mode + "/charts", "spotlight");
        });
        config.routes.get("/data/lazer/packs/{id}", ctx -> forward(ctx, itemPath("packs", ctx.pathParam("id"))));
        config.routes.get("/data/lazer/daily", ctx -> forward(ctx, "/api/v2/daily-challenge/days", "limit"));
        config.routes.get("/data/lazer/daily/{date}", ContentRoutes::daily);

        config.routes.get("/data/lazer/discussions", ctx -> {
            if (!commentsOff(ctx)) forward(ctx, "/api/v2/beatmapsets/discussions", "beatmapset_id");
        });
        config.routes.post("/data/lazer/discussions", ctx -> write(ctx, "POST", DISCUSSIONS, ""));
        config.routes.put("/data/lazer/discussions/{id}", ctx -> write(ctx, "PUT", DISCUSSIONS, "/{id}"));
        config.routes.delete("/data/lazer/discussions/{id}", ctx -> write(ctx, "DELETE", DISCUSSIONS, "/{id}"));
        config.routes.post("/data/lazer/discussions/{id}/kudosu", ctx -> write(ctx, "POST", DISCUSSIONS, "/{id}/kudosu"));
        config.routes.delete("/data/lazer/discussions/{id}/kudosu", ctx -> write(ctx, "DELETE", DISCUSSIONS, "/{id}/kudosu"));
        config.routes.get("/data/lazer/comments", ContentRoutes::comments);
        config.routes.post("/data/lazer/comments", ctx -> write(ctx, "POST", COMMENTS, ""));
        config.routes.put("/data/lazer/comments/{id}", ctx -> write(ctx, "PUT", COMMENTS, "/{id}"));
        config.routes.delete("/data/lazer/comments/{id}", ctx -> write(ctx, "DELETE", COMMENTS, "/{id}"));
        config.routes.post("/data/lazer/comments/{id}/vote", ctx -> write(ctx, "POST", COMMENTS, "/{id}/vote"));
        config.routes.delete("/data/lazer/comments/{id}/vote", ctx -> write(ctx, "DELETE", COMMENTS, "/{id}/vote"));
        config.routes.post("/data/lazer/comments/{id}/pin", ctx -> write(ctx, "POST", COMMENTS, "/{id}/pin"));
        config.routes.delete("/data/lazer/comments/{id}/pin", ctx -> write(ctx, "DELETE", COMMENTS, "/{id}/pin"));

        config.routes.post("/admin/api/content/preview", ContentRoutes::preview);
        config.routes.get("/admin/api/content/{kind}/item", ContentRoutes::item);
        config.routes.post("/admin/api/content/{kind}/save", ContentRoutes::save);
        config.routes.post("/admin/api/content/{kind}/remove", ContentRoutes::remove);
    }

    // ------------------------------------------------------------------ public

    /** A public read of lazer.jar, with only the named query parameters passed on. */
    private static void forward(Context ctx, String path, String... allowed) {
        if (path == null || !linked(ctx)) {
            return;
        }

        Map<String, String> query = new LinkedHashMap<>();

        for (String name : allowed) {
            String value = ctx.queryParam(name);

            if (value != null && value.matches("[\\w.-]{1,64}")) {
                query.put(name, value);
            }
        }

        try {
            publicAnswer(ctx, App.lazer.get(path, query));
        } catch (ApiException e) {
            fail(ctx, e);
        }
    }

    /** One Markdown document: the same answer with the text rendered into {@code html}. */
    private static void document(Context ctx, String kind, String id, String field) {
        String path = itemPath(kind, id);

        if (path == null) {
            ctx.status(404).json(Map.of("status", "This page does not exist."));
            return;
        }

        if (!linked(ctx)) {
            return;
        }

        try {
            publicAnswer(ctx, rendered(App.lazer.get(path, Map.of()), field));
        } catch (ApiException e) {
            fail(ctx, e);
        }
    }

    static JsonNode rendered(JsonNode body, String field) {
        if (body instanceof ObjectNode document) {
            document.put("html", Markdown.render(document.path(field).asText("")));
            document.remove(field);
        }

        return body;
    }

    private static void daily(Context ctx) {
        String date = ctx.pathParam("date");

        if (!date.matches("\\d{4}-\\d{2}-\\d{2}")) {
            ctx.status(404).json(Map.of("status", "There is no challenge on this day."));
            return;
        }

        forward(ctx, "/api/v2/daily-challenge/" + date + "/scores", "limit");
    }

    // ------------------------------------------------------------------ comments

    private static void comments(Context ctx) {
        if (!linked(ctx) || commentsOff(ctx)) {
            return;
        }

        Map<String, String> query = commentQuery(
                ctx.queryParam("commentable_type"),
                ctx.queryParam("commentable_id"),
                ctx.queryParam("parent_id"),
                ctx.queryParam("sort"),
                ctx.queryParam("page"));

        if (query == null) {
            ctx.status(400).json(Map.of("status", "Which page these comments belong to is missing."));
            return;
        }

        UserSession session = Auth.current(ctx);

        try {
            // With the player named, the answer also says which comments they voted for.
            JsonNode body = session == null || !mayWrite()
                    ? App.lazer.get("/api/v2/comments", query)
                    : App.lazer.request("GET", "/api/v2/comments", query, null, null,
                            App.env.getLazerApiKey(), actingAs(session));

            ctx.header("Cache-Control", "private, no-store");
            ctx.json(body);
        } catch (ApiException e) {
            fail(ctx, e);
        }
    }

    /** Writes, edits, deletes or votes as the player of this session. What they may do is lazer.jar's decision. */
    private static final String COMMENTS = "/api/v2/comments";
    private static final String DISCUSSIONS = "/api/v2/beatmapsets/discussions";

    /** The card on the page hides itself when this answers. */
    private static boolean commentsOff(Context ctx) {
        if (App.site.getFrontend().isComments()) {
            return false;
        }
        ctx.status(404).json(Map.of("status", "Comments are turned off on this website."));
        return true;
    }

    private static void write(Context ctx, String method, String path, String suffix) {
        if (commentsOff(ctx)) {
            return;
        }

        UserSession session = Auth.current(ctx);

        if (session == null) {
            ctx.status(401).json(Map.of("status", "Log in to write."));
            return;
        }

        if (Verification.blocksApi(ctx, session) || !linked(ctx)) {
            return;
        }

        if (!mayWrite()) {
            ctx.status(503).json(Map.of("status", "Comments cannot be written on the website yet."));
            return;
        }

        if (!suffix.isEmpty()) {
            String id = ctx.pathParam("id");

            if (!id.matches("\\d{1,18}")) {
                ctx.status(404).json(Map.of("status", "This does not exist."));
                return;
            }

            path += suffix.replace("{id}", id);
        }

        try {
            JsonNode answer = App.lazer.request(method, path, Map.of(), ctx.body(), "application/json",
                    App.env.getLazerApiKey(), actingAs(session));

            ctx.header("Cache-Control", "private, no-store");
            ctx.json(answer);
        } catch (ApiException e) {
            fail(ctx, e);
        }
    }

    private static Map<String, String> actingAs(UserSession session) {
        return Map.of("X-Acting-User", String.valueOf(session.getUserId()));
    }

    private static boolean mayWrite() {
        return !App.env.getLazerApiKey().isBlank();
    }

    // ------------------------------------------------------------------ staff

    /** The text of a document as it was written, for the editor. */
    private static void item(Context ctx) {
        if (AdminRoutes.lazerSession(ctx) == null) {
            return;
        }

        String path = itemPath(ctx.pathParam("kind"), ctx.queryParam("id"));

        if (path == null) {
            ctx.status(404).json(Map.of("status", "This does not exist."));
            return;
        }

        try {
            ctx.header("Cache-Control", "private, no-store");
            ctx.json(App.lazer.get(path, Map.of()));
        } catch (ApiException e) {
            fail(ctx, e);
        }
    }

    private static void save(Context ctx) {
        UserSession session = AdminRoutes.lazerSession(ctx);
        String kind = ctx.pathParam("kind");

        if (session == null) {
            return;
        }

        try {
            if (!(MAPPER.readTree(ctx.body()) instanceof ObjectNode body) || !KINDS.containsKey(kind)) {
                ctx.status(400).json(Map.of("status", "The request could not be read."));
                return;
            }

            if (kind.equals("wiki")) {
                body.put("locale", LOCALE);
            }

            if (itemPath(kind, idOf(kind, body)) == null) {
                ctx.status(400).json(Map.of("status",
                        "The address may only hold letters, digits, spaces and . _ - ( )"));
                return;
            }

            // Whoever edits a post later does not become its author.
            if ((kind.equals("news") || kind.equals("packs")) && body.path("author").asText("").isBlank()) {
                body.put("author", session.getUsername());
            }

            JsonNode answer = App.lazer.request("PUT", KINDS.get(kind), Map.of(), MAPPER.writeValueAsString(body),
                    "application/json", App.env.getLazerApiKey());

            logger.info("Staff <{}> saved {} <{}>", session.getUsername(), kind, idOf(kind, body));
            ctx.header("Cache-Control", "private, no-store");
            ctx.json(answer);
        } catch (ApiException e) {
            fail(ctx, e);
        } catch (java.io.IOException e) {
            ctx.status(400).json(Map.of("status", "The request could not be read."));
        }
    }

    private static void remove(Context ctx) {
        UserSession session = AdminRoutes.lazerSession(ctx);
        String kind = ctx.pathParam("kind");

        if (session == null) {
            return;
        }

        try {
            String id = MAPPER.readTree(ctx.body()).path("id").asText("");
            String path = itemPath(kind, id);

            if (path == null) {
                ctx.status(404).json(Map.of("status", "This does not exist."));
                return;
            }

            // A wiki path can hold slashes, so its delete takes the address as parameters.
            JsonNode answer = kind.equals("wiki")
                    ? App.lazer.request("DELETE", KINDS.get(kind), Map.of("locale", LOCALE, "path", id), null, null,
                            App.env.getLazerApiKey())
                    : App.lazer.request("DELETE", path, Map.of(), null, null, App.env.getLazerApiKey());

            logger.info("Staff <{}> removed {} <{}>", session.getUsername(), kind, id);
            ctx.header("Cache-Control", "private, no-store");
            ctx.json(answer);
        } catch (ApiException e) {
            fail(ctx, e);
        } catch (java.io.IOException e) {
            ctx.status(400).json(Map.of("status", "The request could not be read."));
        }
    }

    private static void preview(Context ctx) {
        if (AdminRoutes.lazerSession(ctx) == null) {
            return;
        }

        try {
            ctx.json(Map.of("html", Markdown.render(MAPPER.readTree(ctx.body()).path("markdown").asText(""))));
        } catch (java.io.IOException e) {
            ctx.status(400).json(Map.of("status", "The request could not be read."));
        }
    }

    private static String idOf(String kind, JsonNode body) {
        return switch (kind) {
            case "news" -> body.path("slug").asText("");
            case "changelog" -> body.path("stream").asText("") + "/" + body.path("version").asText("");
            case "wiki" -> body.path("path").asText("");
            default -> body.path("tag").asText("");
        };
    }

    // ------------------------------------------------------------------ helpers

    /**
     * Where one piece of content lives on lazer.jar, or null when the id cannot be one. The id comes from the address
     * bar, so every segment is checked and encoded before it becomes part of a path.
     */
    static String itemPath(String kind, String id) {
        String base = KINDS.get(kind == null ? "" : kind);
        int segments = "wiki".equals(kind) ? 8 : "changelog".equals(kind) ? 2 : 1;

        if (base == null || id == null || id.length() > 200) {
            return null;
        }

        String[] parts = id.split("/", -1);

        if (parts.length > segments || "changelog".equals(kind) && parts.length != 2
                || !Stream.of(parts).allMatch(part -> part.matches("[\\p{L}\\p{N}_][\\p{L}\\p{N}_ .()-]*"))) {
            return null;
        }

        return base + ("wiki".equals(kind) ? "/" + LOCALE : "") + "/" + Stream.of(parts)
                .map(part -> URLEncoder.encode(part, StandardCharsets.UTF_8).replace("+", "%20"))
                .collect(Collectors.joining("/"));
    }

    static Map<String, String> commentQuery(String type, String id, String parentId, String sort, String page) {
        Map<String, String> query = new LinkedHashMap<>();
        putIfMatches(query, "commentable_type", type, "beatmapset|news_post");
        putIfMatches(query, "commentable_id", id, "\\d{1,10}");
        putIfMatches(query, "parent_id", parentId, "\\d{1,18}");
        putIfMatches(query, "sort", sort, "new|old|top");
        putIfMatches(query, "page", page, "\\d{1,5}");

        if (!query.containsKey("commentable_type") || !query.containsKey("commentable_id")) {
            return null;
        }
        return query;
    }

    private static void putIfMatches(Map<String, String> query, String name, String value, String pattern) {
        if (value != null && value.matches(pattern)) {
            query.put(name, value);
        }
    }

    private static boolean linked(Context ctx) {
        if (App.lazer != null) {
            return true;
        }

        ctx.status(404).json(Map.of("status", "This part of the site needs a lazer server."));
        return false;
    }

    private static void publicAnswer(Context ctx, JsonNode body) {
        ctx.header("Cache-Control", "public, max-age=30");
        ctx.json(body);
    }

    private static void fail(Context ctx, ApiException e) {
        int status = e.getStatus() < 400 ? 502 : e.getStatus();

        if (status >= 500) {
            logger.warn("lazer.jar answered {} to {}: {}", status, ctx.path(), e.getMessage());
        }

        ctx.header("Cache-Control", "no-store");
        ctx.status(status).json(Map.of("status", String.valueOf(e.getMessage())));
    }
}
