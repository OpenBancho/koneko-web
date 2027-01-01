package com.osuserverlist.koneko;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.osuserverlist.koneko.api.BanchoApi;
import com.osuserverlist.koneko.api.FastCache;
import com.osuserverlist.koneko.auth.SessionStore;
import com.osuserverlist.koneko.config.Env;
import com.osuserverlist.koneko.config.SiteConfig;
import com.osuserverlist.koneko.config.SiteConfigLoader;
import com.osuserverlist.koneko.config.SiteSettings;
import com.osuserverlist.koneko.marketplace.Marketplace;
import com.osuserverlist.koneko.marketplace.MarketplaceRoutes;
import com.osuserverlist.koneko.modules.Logging.KonekoWebLogger;
import com.osuserverlist.koneko.plugin.PluginRoutes;
import com.osuserverlist.koneko.plugin.PluginService;
import com.osuserverlist.koneko.routes.AccountRoutes;
import com.osuserverlist.koneko.routes.AdminRoutes;
import com.osuserverlist.koneko.routes.AuthRoutes;
import com.osuserverlist.koneko.routes.DataRoutes;
import com.osuserverlist.koneko.routes.DocsRoutes;
import com.osuserverlist.koneko.routes.ViewRoutes;
import com.osuserverlist.koneko.vue.KonekoVue;

import io.javalin.Javalin;
import io.javalin.http.staticfiles.Location;

/**
 * Entry point of koneko-web, the web frontend of a bancho.jar server.
 *
 * <p>There is no database here. Every page is one Vue component rendered by
 * {@link KonekoVue} from the files in {@code src/main/resources/vue}, and every
 * piece of data comes from the bancho.jar public API through {@link BanchoApi}.
 */
public final class App {

    private static final Logger logger = LoggerFactory.getLogger("Koneko");

    /** Deployment settings, from {@code .env}. */
    public static Env env;

    /** Site texts, from {@code .config/config.yml} and the staff panel, which replaces this object while requests run. */
    public static volatile SiteConfig site;

    /** Client for the bancho.jar public API. */
    public static BanchoApi api;

    /** lazer.jar API v2, or null when LAZER_API_URL is not set. A separate server from {@link #api}. */
    public static BanchoApi lazer;

    private App() {
    }

    public static void main(String[] args) {
        env = Env.load();
        SiteConfig files = SiteConfigLoader.load();
        files.getServer().setRegistration(env.isRegistrationEnabled());
        site = SiteSettings.load(files);
        api = new BanchoApi(env);

        if (env.getLazerApiUrl() != null && !env.getLazerApiUrl().isBlank()) {
            lazer = new BanchoApi(env, env.getLazerApiUrl());
        }

        SessionStore.configure();
        FastCache.configure(env.getFastLoadTtlSeconds(), env.getFastLoadStaleSeconds());
        KonekoVue.configure(env.isDev());
        com.osuserverlist.koneko.theme.ThemeService.init();

        logger.info("Starting koneko-web for <{}> at <{}>", site.getServer().getName(), env.getDomain());
        logger.info("Using the bancho.jar API at <{}>", api.getBaseUrl());
        if (lazer == null) {
            logger.info("lazer.jar is not linked (LAZER_API_URL is empty)");
        } else {
            logger.info("Using the lazer.jar API at <{}>", lazer.getBaseUrl());
        }

        if (FastCache.enabled()) {
            logger.info("FastLoad is on: {}s fresh, {}s stale, {}s in the browser",
                    env.getFastLoadTtlSeconds(), env.getFastLoadStaleSeconds(),
                    env.getFastLoadClientTtlSeconds());
        }

        if (env.isDev()) {
            logger.warn("Running in DEV mode: vue files are re-read per request and cookies are not Secure");
        }

        // The plugins are loaded before the server exists, because Javalin 7
        // takes its routes at creation time: a plugin page has to be known by
        // then or it can never be mounted.
        PluginService.boot(java.nio.file.Path.of(env.getPluginsDir()), site);

        Runtime.getRuntime().addShutdownHook(new Thread(PluginService::shutdown, "koneko-plugins-stop"));

        // Javalin 7 registers everything through the config object, so all the
        // routes are mounted inside create().
        Javalin app = Javalin.create(config -> {
            // /public is served from the classpath, so css and images end up
            // inside the shaded jar.
            config.staticFiles.add("/public", Location.CLASSPATH);

            config.routes.exception(Exception.class, (e, ctx) -> {
                logger.error("Unhandled exception while processing {} {}", ctx.method(), ctx.path(), e);

                if (wantsJsonError(ctx)) {
                    ctx.status(500).json(java.util.Map.of("status", "Internal Server Error"));
                    return;
                }

                renderServerError(ctx);
            });

            config.routes.error(500, "html", App::renderServerError);

            // Javalin answers 413 for anything over 1 MB by default, which a
            // cropped banner passes easily. The upload routes check their own,
            // smaller limits, so this only has to clear the largest of them.
            config.http.maxRequestSize = 8L * 1024 * 1024;

            BanchoApi.passOnVisitors(config);
            // Asked by Docker. The two game servers answer for themselves.
            config.routes.get("/health", ctx -> ctx.header("Cache-Control", "no-store").result("ok"));
            ViewRoutes.register(config);
            AuthRoutes.register(config);
            DataRoutes.register(config);
            com.osuserverlist.koneko.routes.LazerRoutes.register(config);
            com.osuserverlist.koneko.routes.ContentRoutes.register(config);
            com.osuserverlist.koneko.routes.ImageRoutes.register(config);
            com.osuserverlist.koneko.routes.CdnRoutes.register(config);
            com.osuserverlist.koneko.routes.AudioRoutes.register(config);
            com.osuserverlist.koneko.routes.BestReplayRoutes.register(config);
            com.osuserverlist.koneko.routes.SpectateRoutes.register(config);

            // The Markdown documents behind the static text pages.
            DocsRoutes.register(config);

            // The one path that needs the player's own access token, which
            // never leaves this service.
            AccountRoutes.register(config);

            // The staff panel, which needs that token too. Registered before the
            // plugins so no plugin can take over an /admin path.
            // The settings and the marketplace go first: /admin/api/{action} would take their addresses.
            com.osuserverlist.koneko.routes.SiteSettingsRoutes.register(config);
            com.osuserverlist.koneko.routes.ServiceRoutes.register(config);
            com.osuserverlist.koneko.routes.BackupRoutes.register(config);
            MarketplaceRoutes.register(config, new Marketplace(java.nio.file.Path.of(env.getPluginsDir()),
                    java.nio.file.Path.of(Env.CONFIG_DIR, "marketplace.json"),
                    com.osuserverlist.koneko.theme.ThemeService.installed(), env.getMarketplaceUrl(), env.getMarketplacePublicKey(), Marketplace.http()));
            AdminRoutes.register(config);

            // Last, so a plugin can never shadow a core route.
            PluginRoutes.register(config);

            config.requestLogger.http(new KonekoWebLogger());
        });

        app.start(env.getPort());

        // Background jobs only start once the site is actually serving.
        PluginService.afterStart();

        logger.info("koneko-web is listening on port <{}>", env.getPort());
    }

    private static boolean wantsJsonError(io.javalin.http.Context ctx) {
        String path = ctx.path();
        if (path.startsWith("/data/") || path.startsWith("/api/") || path.startsWith("/auth/")
                || path.startsWith("/account/") || path.startsWith("/admin/api/")) {
            return true;
        }
        String accept = ctx.header("Accept");
        return accept != null && accept.contains("application/json") && !accept.contains("text/html");
    }

    static void renderServerError(io.javalin.http.Context ctx) {
        if ("1".equals(ctx.header(KonekoVue.TURBO_HEADER))) {
            ctx.status(500).json(java.util.Map.of("status", "Internal Server Error"));
            return;
        }

        String siteName = site != null && site.getServer() != null ? site.getServer().getName() : "koneko";
        String escaped = KonekoVue.escapeHtml(siteName);
        String html = "<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">"
                + "<title>Error 500 | " + escaped + "</title>"
                + "<link rel=\"stylesheet\" href=\"/css/koneko.css\">"
                + "</head><body><main class=\"page\">"
                + "<section class=\"card card-narrow\">"
                + "<p class=\"muted small\">Error 500</p>"
                + "<h2>Something went wrong</h2>"
                + "<p class=\"muted\">An unexpected error happened while loading this page. "
                + "Please try again in a moment.</p>"
                + "<a class=\"button\" href=\"/\">Go to the front page</a>"
                + "</section></main></body></html>";

        ctx.status(500).contentType("text/html; charset=utf-8").result(html);
    }
}
