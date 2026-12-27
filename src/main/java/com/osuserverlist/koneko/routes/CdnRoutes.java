package com.osuserverlist.koneko.routes;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.javalin.config.JavalinConfig;
import io.javalin.http.Context;

/**
 * The files layout.html takes from CDNs, served by this site: {@code /cdn/<host>/<path>}. Each is fetched once and kept
 * on disk. Used when the setting {@code frontend.local_files} is on, so that no CDN learns who visits the site.
 */
public final class CdnRoutes {

    private static final Logger logger = LoggerFactory.getLogger("CdnRoutes");

    private static final String PREFIX = "/cdn/";
    private static final Path CACHE_DIR = Path.of("data", "cdn-cache");
    private static final int MAX_BYTES = 8 * 1024 * 1024;

    /** All that is ever fetched, so nobody can steer this to another file. A new CDN file in layout.html belongs here. */
    private static final Pattern ALLOWED = Pattern.compile("cdn\\.jsdelivr\\.net/npm/flag-icons@7\\.2\\.3/(css|flags)/[a-z0-9./-]+"
            + "|cdnjs\\.cloudflare\\.com/ajax/libs/font-awesome/5\\.15\\.4/(css|webfonts)/[a-z0-9.-]+"
            + "|unpkg\\.com/vue@3\\.5\\.13/dist/vue\\.global\\.prod\\.js"
            + "|fonts\\.cdnfonts\\.com/(css/torus|s/51361/[A-Za-z0-9.]+)"
            + "|fonts\\.googleapis\\.com/css2\\?family=M\\+PLUS\\+Rounded\\+1c:wght@400;500;700;800&display=swap"
            + "|fonts\\.gstatic\\.com/s/mplusrounded1c/[A-Za-z0-9._/-]+");

    private static final Pattern HOST = Pattern.compile("https://(cdn\\.jsdelivr\\.net/npm/flag-icons@|cdnjs\\.cloudflare\\.com/ajax/libs/font-awesome/"
            + "|unpkg\\.com/vue@|fonts\\.cdnfonts\\.com/|fonts\\.googleapis\\.com/css2|fonts\\.gstatic\\.com/s/)");
    private static final Pattern PRECONNECT = Pattern.compile("<link rel=\"preconnect\"[^>]*>");
    /** The addresses inside this sheet are rewritten too, so it no longer matches its checksum. */
    private static final Pattern TORUS_CHECKSUM = Pattern.compile("(href=\"/cdn/fonts\\.cdnfonts\\.com/css/torus\")\\s+integrity=\"[^\"]*\"");

    private static final Map<String, String> TYPES = Map.of("css", "text/css; charset=utf-8", "js", "text/javascript; charset=utf-8",
            "svg", "image/svg+xml", "woff", "font/woff", "woff2", "font/woff2", "ttf", "font/ttf", "eot", "application/vnd.ms-fontobject");

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6)).build();
    private static final Semaphore UPSTREAM = new Semaphore(8);

    private CdnRoutes() {
    }

    public static void register(JavalinConfig config) {
        config.routes.get(PREFIX + "<file>", CdnRoutes::serve);
    }

    /** The page or stylesheet with the addresses of the CDNs turned into those of this site. */
    public static String local(String text) {
        String own = PRECONNECT.matcher(text).replaceAll("");
        own = HOST.matcher(own).replaceAll(PREFIX + "$1");
        return TORUS_CHECKSUM.matcher(own).replaceAll("$1");
    }

    static boolean allowed(String file) {
        return ALLOWED.matcher(file).matches() && !file.contains("..");
    }

    private static void serve(Context ctx) {
        String query = ctx.queryString();
        String file = ctx.pathParam("file") + (query == null || !ctx.pathParam("file").endsWith("/css2") ? ""
                : "?" + query.replace("%3B", ";").replace("%40", "@").replace("%3A", ":"));

        if (!allowed(file)) {
            ctx.status(404);
            return;
        }

        String name = file.substring(file.lastIndexOf('/') + 1);
        String type = file.contains("/css2?") || file.endsWith("/css/torus") ? "css" : name.substring(name.lastIndexOf('.') + 1);

        try {
            byte[] bytes = read(file);
            if (type.equals("css")) {
                bytes = local(new String(bytes, StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8);
            }
            ctx.header("Cache-Control", "public, max-age=2592000");
            ctx.header("X-Content-Type-Options", "nosniff");
            ctx.contentType(TYPES.getOrDefault(type, "application/octet-stream"));
            ctx.result(bytes);
        } catch (IOException e) {
            logger.warn("Could not fetch <{}>: {}", file, e.getMessage());
            ctx.header("Cache-Control", "no-store");
            ctx.status(502);
        }
    }

    private static byte[] read(String file) throws IOException {
        Path target = CACHE_DIR.resolve(file.replaceAll("[^A-Za-z0-9./-]", "_"));
        if (Files.isRegularFile(target)) {
            return Files.readAllBytes(target);
        }

        try {
            UPSTREAM.acquire();
            try {
                HttpResponse<byte[]> answer = HTTP.send(HttpRequest.newBuilder(URI.create("https://" + file))
                        .timeout(Duration.ofSeconds(15))
                        // Google sends browsers it does not know one large font instead of small parts.
                        .header("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0 Safari/537.36")
                        .build(), HttpResponse.BodyHandlers.ofByteArray());
                byte[] body = answer.body();
                if (answer.statusCode() != 200 || body.length == 0 || body.length > MAX_BYTES) {
                    throw new IOException("the answer was " + answer.statusCode() + " with " + body.length + " bytes");
                }
                Files.createDirectories(target.getParent());
                Path fresh = Files.createTempFile(target.getParent(), "new", ".tmp");
                Files.write(fresh, body);
                Files.move(fresh, target, StandardCopyOption.REPLACE_EXISTING);
                return body;
            } finally {
                UPSTREAM.release();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted");
        }
    }
}
