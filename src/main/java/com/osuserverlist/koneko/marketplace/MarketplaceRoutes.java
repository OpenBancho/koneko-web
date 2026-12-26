package com.osuserverlist.koneko.marketplace;

import java.io.IOException;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.osuserverlist.koneko.auth.UserSession;
import com.osuserverlist.koneko.routes.AdminRoutes;
import com.osuserverlist.koneko.theme.ThemeService;

import io.javalin.config.JavalinConfig;
import io.javalin.http.Context;
import io.javalin.http.Handler;

/**
 * The marketplace behind the staff panel.
 *
 * <p>Installing a plugin runs its code on all three servers, so this is for developers only and there is no API behind it that
 * would check again.</p>
 */
public final class MarketplaceRoutes {

    private static final Logger logger = LoggerFactory.getLogger("Marketplace");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** One thing the page can do. {@code body} is what the browser sent. */
    private interface Action {
        void run(JsonNode body, UserSession session) throws IOException;
    }

    private MarketplaceRoutes() {
    }

    public static void register(JavalinConfig config, Marketplace marketplace) {
        config.routes.get("/admin/api/marketplace", ctx -> {
            if (developer(ctx) == null) {
                return;
            }
            Map<String, Object> view = marketplace.view(ctx.queryParam("refresh") != null);
            view.put("activeTheme", ThemeService.getAdminState().get("activeThemeId"));
            ctx.header("Cache-Control", "private, no-store");
            ctx.json(view);
        });

        config.routes.get("/admin/api/marketplace/image/{name}", ctx -> {
            if (developer(ctx) == null) {
                return;
            }
            String name = ctx.pathParam("name");
            try {
                byte[] image = marketplace.image(name);
                ctx.header("Cache-Control", "private, max-age=31536000, immutable");
                ctx.header("X-Content-Type-Options", "nosniff");
                ctx.contentType("image/" + (name.endsWith(".jpg") ? "jpeg" : name.substring(name.indexOf('.') + 1)));
                ctx.result(image);
            } catch (Marketplace.NotFound e) {
                ctx.status(404);
            } catch (IOException e) {
                logger.warn("A marketplace picture could not be loaded ({})", e.getClass().getSimpleName());
                ctx.status(502);
            }
        });

        config.routes.post("/admin/api/marketplace/install", action("installed", (body, session) ->
                marketplace.install(body.path("id").asText())));
        config.routes.post("/admin/api/marketplace/remove", action("removed", (body, session) ->
                marketplace.remove(body.path("id").asText())));
        config.routes.post("/admin/api/marketplace/toggle", action("turned on or off", (body, session) ->
                marketplace.setEnabled(body.path("id").asText(), body.path("enabled").asBoolean())));
        config.routes.post("/admin/api/marketplace/install-theme", action("installed the theme", (body, session) -> {
            Marketplace.ThemeDownload download = marketplace.theme(body.path("id").asText());
            ThemeService.install(download.theme(), download.image(), download.imageType(), session.getUsername());
        }));
        config.routes.post("/admin/api/marketplace/remove-theme", action("removed the theme", (body, session) ->
                ThemeService.remove(body.path("id").asText(), session.getUsername())));
        config.routes.post("/admin/api/marketplace/key", action("changed the marketplace key", (body, session) ->
                marketplace.setAccessKey(body.path("key").asText().trim())));
    }

    private static UserSession developer(Context ctx) {
        UserSession session = AdminRoutes.requireStaff(ctx);
        if (session != null && !AdminRoutes.mayManagePlugins(session)) {
            ctx.status(403).json(Map.of("status", "Plugins can only be managed by a developer."));
            return null;
        }
        return session;
    }

    private static Handler action(String what, Action action) {
        return ctx -> {
            UserSession session = developer(ctx);
            if (session == null) {
                return;
            }

            try {
                JsonNode body = MAPPER.readTree(ctx.body());
                action.run(body, session);
                // The id only: the body of one of these requests is the access key.
                logger.info("Staff <{}> {} <{}>", session.getUsername(), what, body.path("id").asText());
                ctx.json(Map.of("status", "success"));
            } catch (JsonProcessingException e) {
                ctx.status(400).json(Map.of("status", "The request is not valid JSON."));
            } catch (IllegalArgumentException e) {
                ctx.status(400).json(Map.of("status", String.valueOf(e.getMessage())));
            } catch (IOException e) {
                logger.error("Staff <{}> could not finish a marketplace action", session.getUsername(), e);
                ctx.status(502).json(Map.of("status", e instanceof Marketplace.Problem ? e.getMessage() : "The marketplace or the plugins folder cannot be used right now."));
            }
        };
    }
}
