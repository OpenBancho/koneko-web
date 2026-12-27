package com.osuserverlist.koneko.routes;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.osuserverlist.koneko.App;
import com.osuserverlist.koneko.api.ApiException;
import com.osuserverlist.koneko.auth.UserSession;
import com.osuserverlist.koneko.config.SiteConfig;
import com.osuserverlist.koneko.config.SiteSettings;
import com.osuserverlist.koneko.docs.Docs;
import com.osuserverlist.koneko.plugin.PageAccess;

import io.javalin.config.JavalinConfig;
import io.javalin.http.Context;

/**
 * The "Customize" and "Settings" pages of the staff panel. The website keeps its own texts and pictures; what the games show is kept
 * by bancho.jar, which also gets a copy of the two settings both need: the name and the default profile banner.
 */
public final class SiteSettingsRoutes {

    private static final Logger logger = LoggerFactory.getLogger("SiteSettings");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String GAME_SETTINGS = "/api/v1/admin/settings";

    /** The whole site refuses larger requests, see App. */
    private static final int MAX_PICTURE_BYTES = 8 * 1024 * 1024;

    /** shortcut: replaced pictures stay here, clean up once somebody uploads so many that it matters. */
    private static final Path PICTURES = Path.of("data", "site-pictures");

    private static final Map<String, String> TYPES = Map.of("png", "image/png", "jpg", "image/jpeg",
            "webp", "image/webp", "gif", "image/gif", "mp4", "video/mp4");

    private SiteSettingsRoutes() {
    }

    public static void register(JavalinConfig config) {
        config.routes.get("/admin/api/site", SiteSettingsRoutes::read);
        config.routes.post("/admin/api/site", SiteSettingsRoutes::save);
        config.routes.post("/admin/api/site/picture", SiteSettingsRoutes::upload);
        config.routes.post("/admin/api/site/avatar", SiteSettingsRoutes::defaultAvatar);
        config.routes.get("/img/site/{file}", SiteSettingsRoutes::picture);
    }

    private static void read(Context ctx) {
        UserSession session = AdminRoutes.themeSession(ctx);
        if (session == null) {
            return;
        }
        try {
            JsonNode game = App.api.getAuthed(GAME_SETTINGS, Map.of(), session.getTokens().getAccessToken())
                    .path("settings");
            ctx.header("Cache-Control", "private, no-store");
            ctx.json(Map.of("site", SiteSettings.view(App.site), "pages", PageAccess.pages(), "game", game));
        } catch (ApiException e) {
            AdminRoutes.fail(ctx, e, "site");
        }
    }

    private static void save(Context ctx) throws IOException {
        UserSession session = AdminRoutes.themeSession(ctx);
        if (session == null) {
            return;
        }

        // Two saves at once would each start from the same old settings and lose one of them.
        synchronized (SiteSettingsRoutes.class) {
            try {
                JsonNode body = body(ctx);
                SiteConfig next = SiteSettings.change(App.site, body.path("site"));

                // The games first: when they refuse something, nothing has changed yet.
                App.api.request("POST", GAME_SETTINGS, null, gameSettings(body.path("game"), next).toString(),
                        "application/json", session.getTokens().getAccessToken());
                SiteSettings.write(next);
                App.site = next;
                Docs.refresh();

                logger.info("Staff <{}> changed the settings of the site", session.getUsername());
                ctx.json(Map.of("status", "success"));
            } catch (SiteSettings.Invalid e) {
                refuse(ctx, 400, e.getMessage());
            } catch (ApiException e) {
                AdminRoutes.fail(ctx, e, "site");
            }
        }
    }

    private static JsonNode body(Context ctx) {
        try {
            return MAPPER.readTree(ctx.body());
        } catch (IOException e) {
            return JsonNodeFactory.instance.missingNode();
        }
    }

    private static ObjectNode gameSettings(JsonNode sent, SiteConfig site) {
        ObjectNode game = sent.isObject() ? sent.deepCopy() : MAPPER.createObjectNode();
        game.put("serverName", site.getServer().getName());
        game.put("profileBanner", site.getServer().getProfileBanner());
        return game;
    }

    private static void upload(Context ctx) throws IOException {
        UserSession session = uploader(ctx);
        if (session == null) {
            return;
        }
        byte[] bytes = ctx.bodyAsBytes();
        String type = typeOf(bytes);
        if (type == null) {
            refuse(ctx, 415, "Choose a PNG, JPEG, WebP or GIF picture, or an MP4 video.");
            return;
        }

        String name = sha256(bytes).substring(0, 32) + "." + type;
        Path file = PICTURES.resolve(name);
        if (!Files.exists(file)) {
            Files.createDirectories(PICTURES);
            Path temporary = Files.createTempFile(PICTURES, "upload", ".tmp");
            Files.write(temporary, bytes);
            Files.move(temporary, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        logger.info("Staff <{}> uploaded the picture <{}>", session.getUsername(), name);
        ctx.json(Map.of("status", "success", "url", "/img/site/" + name));
    }

    private static void defaultAvatar(Context ctx) {
        UserSession session = uploader(ctx);
        if (session == null) {
            return;
        }
        try {
            ctx.json(App.api.requestBytes("POST", GAME_SETTINGS + "/avatar", ctx.bodyAsBytes(), "image/png",
                    session.getTokens().getAccessToken()));
        } catch (ApiException e) {
            AdminRoutes.fail(ctx, e, "avatar");
        }
    }

    /** @return the session, or null when an answer has already been sent */
    private static UserSession uploader(Context ctx) {
        UserSession session = AdminRoutes.themeSession(ctx);
        if (session == null) {
            return null;
        }
        if (!AccountRoutes.sameOrigin(ctx)) {
            refuse(ctx, 403, "Cross-site uploads are not allowed.");
            return null;
        }
        if (ctx.contentLength() <= 0 || ctx.contentLength() > MAX_PICTURE_BYTES) {
            refuse(ctx, 413, "The file is too large (8 MB maximum).");
            return null;
        }
        return session;
    }

    private static void picture(Context ctx) throws IOException {
        String name = ctx.pathParam("file");
        Path file = PICTURES.resolve(name.matches("[0-9a-f]{32}\\.[a-z0-9]{3,4}") ? name : "none");
        String type = TYPES.get(name.substring(name.lastIndexOf('.') + 1));
        if (type == null || !Files.isRegularFile(file)) {
            ctx.status(404).result("No such picture.");
            return;
        }
        // The name is the hash of the bytes, so the answer never changes.
        ctx.header("Cache-Control", "public, max-age=31536000, immutable");
        ctx.header("X-Content-Type-Options", "nosniff");
        BestReplayRoutes.sendFile(ctx, file, type);
    }

    /** What the bytes are, whatever the browser called them. Null for anything that is not shown as it is. */
    static String typeOf(byte[] bytes) {
        String head = new String(bytes, 0, Math.min(bytes.length, 12), java.nio.charset.StandardCharsets.ISO_8859_1);
        if (head.startsWith("\u0089PNG\r\n\u001a\n")) return "png";
        if (head.startsWith("\u00ff\u00d8\u00ff")) return "jpg";
        if (head.startsWith("GIF87a") || head.startsWith("GIF89a")) return "gif";
        if (head.startsWith("RIFF") && head.startsWith("WEBP", 8)) return "webp";
        if (head.startsWith("ftyp", 4)) return "mp4";
        return null;
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void refuse(Context ctx, int status, String message) {
        ctx.status(status).json(Map.of("status", message));
    }
}
