package com.osuserverlist.koneko.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.Test;

import com.osuserverlist.koneko.config.Env;
import com.sun.net.httpserver.HttpServer;

import io.javalin.Javalin;

/** bancho.jar limits wrong logins per address, so it has to see the visitor's and not this server's. */
class VisitorAddressTest {

    @Test
    void everyVisitorIsPassedOnWithTheirOwnAddress() throws Exception {
        List<String> seen = new CopyOnWriteArrayList<>();
        HttpServer game = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        game.createContext("/", exchange -> {
            seen.add(String.valueOf(exchange.getRequestHeaders().getFirst("X-Real-IP")));
            exchange.sendResponseHeaders(200, 2);
            exchange.getResponseBody().write("{}".getBytes());
            exchange.close();
        });
        game.start();

        BanchoApi api = new BanchoApi(Env.load(), "http://127.0.0.1:" + game.getAddress().getPort());
        Javalin website = Javalin.create(config -> {
            BanchoApi.passOnVisitors(config);
            config.routes.get("/login", ctx -> api.passwordGrant("Lena", "secret", "identify"));
        }).start("127.0.0.1", 0);

        try (HttpClient browser = HttpClient.newHttpClient()) {
            URI login = URI.create("http://127.0.0.1:" + website.port() + "/login");
            browser.send(HttpRequest.newBuilder(login).header("X-Real-IP", "203.0.113.7").build(),
                    HttpResponse.BodyHandlers.discarding());
            browser.send(HttpRequest.newBuilder(login).header("X-Real-IP", "203.0.113.8").build(),
                    HttpResponse.BodyHandlers.discarding());
            browser.send(HttpRequest.newBuilder(login).build(), HttpResponse.BodyHandlers.discarding());
            // Outside of a visit, for example in a plugin's job, there is nobody to name.
            api.get("/api/v1/get_matches", Map.of());
        } finally {
            website.stop();
            game.stop(0);
        }

        assertEquals(List.of("203.0.113.7", "203.0.113.8", "127.0.0.1", "null"), seen);
    }
}
