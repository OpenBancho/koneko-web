package com.osuserverlist.koneko.routes;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.osuserverlist.koneko.App;
import com.osuserverlist.koneko.api.ApiException;
import com.osuserverlist.koneko.auth.SessionStore;
import com.osuserverlist.koneko.auth.UserSession;

import io.javalin.config.JavalinConfig;
import io.javalin.http.Context;

/** How the three servers are doing, for the "Server" page of the staff panel. */
public final class ServiceRoutes {

    private static final Logger logger = LoggerFactory.getLogger("ServiceRoutes");
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<Map<String, Object>> FIELDS = new TypeReference<>() { };

    private ServiceRoutes() {
    }

    @FunctionalInterface
    interface Question {
        JsonNode ask() throws ApiException;
    }

    public static void register(JavalinConfig config) {
        config.routes.get("/admin/api/services", ServiceRoutes::services);
    }

    private static void services(Context ctx) {
        UserSession session = AdminRoutes.themeSession(ctx);
        if (session == null) {
            return;
        }
        if (!AdminRoutes.mayManagePlugins(session)) {
            ctx.status(403).json(Map.of("status", "This page is for developers."));
            return;
        }

        // Side by side: a server that does not answer must not hold up the other.
        String token = session.getTokens().getAccessToken();
        CompletableFuture<Map<String, Object>> bancho = CompletableFuture.supplyAsync(
                () -> ask("bancho.jar", () -> App.api.getAuthed("/api/v1/admin/system", Map.of(), token)));
        CompletableFuture<Map<String, Object>> lazer = CompletableFuture.supplyAsync(ServiceRoutes::lazer);

        ctx.header("Cache-Control", "private, no-store");
        ctx.json(Map.of("bancho", bancho.join(), "lazer", lazer.join(), "website", website()));
    }

    private static Map<String, Object> website() {
        Map<String, Object> stats = SystemStats.read();
        String version = App.class.getPackage().getImplementationVersion();
        stats.put("state", "running");
        stats.put("version", version == null ? "" : version);
        stats.put("sessions", SessionStore.size());
        return stats;
    }

    private static Map<String, Object> lazer() {
        if (App.lazer == null) {
            return Map.of("state", "off");
        }
        String key = App.env.getLazerApiKey();
        // Without the key lazer.jar only says that it is there.
        return key.isBlank() ? ask("lazer.jar", () -> App.lazer.get("/", Map.of()))
                : ask("lazer.jar", () -> App.lazer.getAuthed("/api/v2/admin/system", Map.of(), key));
    }

    /** @return the numbers of a server with how long it took to get them, or why there are none */
    static Map<String, Object> ask(String name, Question question) {
        long start = System.nanoTime();
        Map<String, Object> answer = new LinkedHashMap<>();
        try {
            answer.putAll(MAPPER.convertValue(question.ask(), FIELDS));
            answer.put("state", "running");
        } catch (ApiException e) {
            logger.warn("{} did not answer the staff panel: {}", name, e.getMessage());
            // Any answer of its own means that it runs, only not as the panel expects.
            answer.put("state", e.getStatus() == 401 || e.getStatus() == 403 || e.getStatus() == 404 ? "refused" : "down");
        }
        answer.put("answered_ms", (System.nanoTime() - start) / 1_000_000);
        return answer;
    }
}
