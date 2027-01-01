package com.osuserverlist.koneko.vue;

import com.osuserverlist.koneko.theme.ThemeService;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystemAlreadyExistsException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.osuserverlist.koneko.App;
import com.osuserverlist.koneko.auth.Auth;
import com.osuserverlist.koneko.auth.UserSession;
import com.osuserverlist.koneko.routes.AdminRoutes;
import com.osuserverlist.koneko.routes.CdnRoutes;

import io.javalin.http.Context;
import io.javalin.http.Handler;

/**
 * A tiny Vue layer in the spirit of the JavalinVue plugin.
 *
 * <p>The plugin itself only exists up to Javalin 6 - Javalin 7 dropped it, so
 * this class does the same three things it did, and nothing more:
 *
 * <ul>
 *   <li>{@code layout.html} is the single HTML shell of the site;</li>
 *   <li>{@code @componentRegistration} is replaced by the relevant {@code .vue} components:
 *       shared components for all pages, the active page view, and staff/admin components
 *       only for authenticated staff members;</li>
 *   <li>{@code @routeComponent} is replaced by the component of the route being
 *       served, which is what makes one route one line.</li>
 * </ul>
 *
 * <p>In production everything is read from the classpath once and cached. In development ({@code LEVEL=DEV})
 * the files are re-read from {@code src/main/resources/vue} on every request.
 */
public final class KonekoVue {

    private static final Logger logger = LoggerFactory.getLogger("KonekoVue");

    private static final String CLASSPATH_ROOT = "/vue";
    private static final Path DEV_ROOT = Paths.get("src", "main", "resources", "vue");

    private static final String LAYOUT = "layout.html";
    private static final Pattern COMPONENT_MARKER = marker("@componentRegistration");
    private static final Pattern ROUTE_MARKER = marker("@routeComponent");
    private static final Pattern PLUGIN_HEAD_MARKER = marker("@pluginHead");
    private static final Pattern PLUGIN_BODY_MARKER = marker("@pluginBody");
    private static final Pattern META_TAGS_MARKER = marker("@metaTags");
    private static final Pattern THEME_MARKER = marker("@themeStyle");
    private static final String META_ATTR = "koneko.meta";

    /** Per-request HTML title and OpenGraph/Twitter card values. */
    public record PageMeta(String title, String description, String image, String type) {
    }

    public static void setMeta(Context ctx, String title, String description, String image, String type) {
        ctx.attribute(META_ATTR, new PageMeta(title, description, image, type));
    }

    public static String escapeHtml(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    static String renderMetaTags(PageMeta meta, String siteName) {
        String title = meta != null && meta.title() != null && !meta.title().isBlank() ? meta.title() : siteName;
        String description = meta != null && meta.description() != null ? meta.description() : "";
        String image = meta != null && meta.image() != null ? meta.image() : "";
        String type = meta != null && meta.type() != null && !meta.type().isBlank() ? meta.type() : "website";

        StringBuilder tags = new StringBuilder();
        tags.append("<meta property=\"og:title\" content=\"").append(escapeHtml(title)).append("\">\n");
        tags.append("    <meta property=\"og:type\" content=\"").append(escapeHtml(type)).append("\">\n");
        if (!description.isBlank()) {
            tags.append("    <meta name=\"description\" content=\"").append(escapeHtml(description)).append("\">\n");
            tags.append("    <meta property=\"og:description\" content=\"").append(escapeHtml(description)).append("\">\n");
        }
        if (!image.isBlank()) {
            tags.append("    <meta property=\"og:image\" content=\"").append(escapeHtml(image)).append("\">\n");
        }
        tags.append("    <meta name=\"twitter:card\" content=\"")
                .append(image.isBlank() ? "summary" : "summary_large_image").append("\">\n");
        tags.append("    <meta name=\"twitter:title\" content=\"").append(escapeHtml(title)).append("\">");
        if (!description.isBlank()) {
            tags.append("\n    <meta name=\"twitter:description\" content=\"").append(escapeHtml(description)).append("\">");
        }
        if (!image.isBlank()) {
            tags.append("\n    <meta name=\"twitter:image\" content=\"").append(escapeHtml(image)).append("\">");
        }
        return tags.toString();
    }

    /** A stylesheet or script of /public, referenced with a version query: /css/koneko.css?v=anything */
    private static final Pattern ASSET_REFERENCE = Pattern.compile("(/(?:css|js)/[A-Za-z0-9._-]+\\.(?:css|js))\\?v=[^\"'\\s>]*");

    private static final Map<String, String> assetVersions = new ConcurrentHashMap<>();

    private static final Pattern HTML_COMMENT = Pattern.compile("<!--[\\s\\S]*?-->");
    private static final Pattern BLOCK_COMMENT = Pattern.compile("/\\*[\\s\\S]*?\\*/");
    private static final Pattern LINE_COMMENT = Pattern.compile("(?m)^[ \\t]*//.*$");
    private static final Pattern MULTI_NEWLINES = Pattern.compile("\\n{3,}");

    private static Pattern marker(String name) {
        return Pattern.compile("^[ \\t]*" + Pattern.quote(name) + "[ \\t]*$", Pattern.MULTILINE);
    }

    private static boolean devMode;

    private static volatile String cachedLayout;
    private static volatile String cachedPublicShared;
    private static volatile SharedScript cachedSharedScript;
    private static volatile String cachedAdminShared;
    private static volatile String cachedAdminViews;
    private static final Map<String, String> cachedViews = new ConcurrentHashMap<>();

    // Filled by the plugin host at boot. They stay null when no plugin is
    // loaded, which keeps a plugin-free site byte for byte what it was.
    private static volatile Supplier<String> pluginComponents;
    private static volatile Supplier<String> pluginStaffComponents;
    private static volatile Supplier<String> pluginHead;
    private static volatile Supplier<String> pluginBodyEnd;
    private static volatile BiConsumer<Context, String> renderHook;

    private KonekoVue() {
    }

    /**
     * @param dev when true, the .vue files are re-read per request from the
     *            source tree instead of the classpath.
     */
    public static void configure(boolean dev) {
        devMode = dev;
        cachedLayout = null;
        cachedPublicShared = null;
        cachedSharedScript = null;
        cachedAdminShared = null;
        cachedAdminViews = null;
        cachedViews.clear();
    }

    /**
     * Lets the plugin host contribute to the shell: the components of every
     * plugin, plus whatever they asked to put in the head and at the end of the
     * body.
     */
    public static void setPluginSources(Supplier<String> components, Supplier<String> staffComponents,
            Supplier<String> head, Supplier<String> bodyEnd) {

        pluginComponents = components;
        pluginStaffComponents = staffComponents;
        pluginHead = head;
        pluginBodyEnd = bodyEnd;
    }

    /** Called on every page render, so plugins can see the traffic. */
    public static void setRenderHook(BiConsumer<Context, String> hook) {
        renderHook = hook;
    }

    /** A handler rendering one component as a full page. */
    public static Handler component(String name) {
        return component(name, 200);
    }

    /** A handler rendering one component as a full page with a given status. */
    public static Handler component(String name, int status) {
        return ctx -> render(ctx, name, status);
    }

    /** The request header turbo.js sets: it wants the page as data to swap in, not as a whole document. */
    public static final String TURBO_HEADER = "X-Koneko-Turbo";

    private static void render(Context ctx, String component, int status) throws IOException {
        // The same address answers a browser with a page and turbo.js with JSON, so a cache must tell them apart.
        ctx.header("Vary", TURBO_HEADER);

        if (!App.site.getFrontend().isSearchEngines()) {
            ctx.header("X-Robots-Tag", "noindex");
        }

        if ("1".equals(ctx.header(TURBO_HEADER))) {
            renderTurbo(ctx, component, status);
            return;
        }

        String shared = "<script src=\"" + SHARED_PATH + crc(sharedScript()) + ".js\"></script>\n";
        String html = replace(layout(), COMPONENT_MARKER, shared + pageComponents(ctx, component) + fromPlugin(pluginComponents));
        // The root component decides which page is on screen, which is what lets turbo.js change it without a load.
        html = replace(html, ROUTE_MARKER, "<component :is=\"view\" :key=\"navKey\"></component>");
        html = html.replace("@routeName", component);
        String siteName = App.site != null && App.site.getServer() != null ? App.site.getServer().getName() : "koneko";
        PageMeta meta = ctx.attribute(META_ATTR);
        String pageTitle = meta != null && meta.title() != null && !meta.title().isBlank()
                ? meta.title() + " | " + siteName
                : siteName;
        html = html.replace("@pageTitle", escapeHtml(pageTitle));
        html = replace(html, META_TAGS_MARKER, renderMetaTags(meta, siteName));
        html = html.replace("@themeAttributes", ThemeService.htmlAttributes());
        html = replace(html, THEME_MARKER, ThemeService.head(ctx.path()));
        html = replace(html, PLUGIN_HEAD_MARKER, fromPlugin(pluginHead));
        html = replace(html, PLUGIN_BODY_MARKER, fromPlugin(pluginBodyEnd));
        html = versionAssets(html);

        if (App.site.getFrontend().isLocalFiles()) {
            html = CdnRoutes.local(html);
        }

        BiConsumer<Context, String> hook = renderHook;

        if (hook != null) {
            hook.accept(ctx, component);
        }

        html = HTML_COMMENT.matcher(html).replaceAll("");
        html = MULTI_NEWLINES.matcher(html).replaceAll("\n\n");

        ctx.status(status);
        ctx.contentType("text/html; charset=utf-8");
        ctx.result(html);
    }

    /**
     * The page as data, for turbo.js: only the components the shell does not already have. The shared components, the
     * plugins' components and the theme all arrived with the first page, so what travels is the one view (and, for
     * staff, nothing more than a page load would have carried).
     */
    private static void renderTurbo(Context ctx, String component, int status) throws IOException {
        String html = pageComponents(ctx, component);
        html = versionAssets(html);
        html = HTML_COMMENT.matcher(html).replaceAll("");
        html = MULTI_NEWLINES.matcher(html).replaceAll("\n\n");

        BiConsumer<Context, String> hook = renderHook;

        if (hook != null) {
            hook.accept(ctx, component);
        }

        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("view", component);
        body.put("status", status);
        body.put("html", html);

        // Depends on the session (staff get more components), so no shared cache may keep it.
        ctx.header("Cache-Control", "private, no-store");
        ctx.status(status);
        ctx.json(body);
    }

    /** Where the browser gets the shared components from, followed by their version. */
    public static final String SHARED_PATH = "/app/shared-";

    private static final Pattern SCRIPT_BLOCK = Pattern.compile("(?is)<script>(.*?)</script>");

    /**
     * The shared components as one script, so that a browser keeps them instead of getting them again with every page.
     * They are most of a page. The markup goes into the document first, because the components look for it by id.
     */
    private static String sharedScript() throws IOException {
        boolean local = App.site.getFrontend().isLocalFiles();
        SharedScript cached = cachedSharedScript;
        if (!devMode && cached != null && cached.local() == local) {
            return cached.source();
        }

        String components = versionAssets(publicSharedComponents());
        if (local) {
            components = CdnRoutes.local(components);
        }

        StringBuilder scripts = new StringBuilder();
        Matcher blocks = SCRIPT_BLOCK.matcher(components);
        while (blocks.find()) {
            scripts.append(blocks.group(1).strip()).append("\n;\n");
        }
        String source = "document.body.insertAdjacentHTML(\"beforeend\", "
                + new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(blocks.replaceAll("")) + ");\n" + scripts;
        cachedSharedScript = new SharedScript(local, source);
        return source;
    }

    private record SharedScript(boolean local, String source) {
    }

    /** Answers {@link #SHARED_PATH}. */
    public static void serveShared(Context ctx) throws IOException {
        String source = sharedScript();
        // Right after an update a page of the version before may still ask for its script. It gets the new one, but does not keep it.
        boolean current = ctx.path().equals(SHARED_PATH + crc(source) + ".js");
        ctx.header("Cache-Control", current ? "public, max-age=31536000, immutable" : "no-store");
        ctx.contentType("text/javascript; charset=utf-8");
        ctx.result(source);
    }

    /**
     * Gives every /css and /js reference the version of the file it points at.
     *
     * <p>The numbers that used to be typed into layout.html were never bumped when a stylesheet changed, so a browser
     * (or a CDN in front of the site) kept serving the old file under the unchanged address and new pages came out
     * unstyled. The version is now a hash of the file's content: it moves exactly when the file does.
     */
    private static String versionAssets(String html) {
        return ASSET_REFERENCE.matcher(html).replaceAll(match ->
                Matcher.quoteReplacement(match.group(1) + "?v=" + assetVersion(match.group(1))));
    }

    private static String assetVersion(String path) {
        if (devMode) {
            return hashOf(path);
        }

        return assetVersions.computeIfAbsent(path, KonekoVue::hashOf);
    }

    private static String hashOf(String path) {
        try {
            byte[] bytes = null;
            Path dev = Paths.get("src", "main", "resources", "public").resolve(path.substring(1));

            if (devMode && Files.isRegularFile(dev)) {
                bytes = Files.readAllBytes(dev);
            } else {
                try (InputStream in = KonekoVue.class.getResourceAsStream("/public" + path)) {
                    if (in != null) {
                        bytes = in.readAllBytes();
                    }
                }
            }

            if (bytes == null) {
                return "0";
            }

            return crc(bytes);
        } catch (IOException e) {
            return "0";
        }
    }

    private static String crc(String text) {
        return crc(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static String crc(byte[] bytes) {
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        crc.update(bytes);
        return Long.toHexString(crc.getValue());
    }

    /** A plugin contribution, or an empty string when there is none. */
    private static String fromPlugin(Supplier<String> source) {
        if (source == null) {
            return "";
        }

        String value = source.get();

        return value == null ? "" : value;
    }

    private static String layout() throws IOException {
        String cached = cachedLayout;

        if (cached != null && !devMode) {
            return cached;
        }

        String layout = readFile(LAYOUT);

        if (!ROUTE_MARKER.matcher(layout).find()) {
            logger.warn("{} has no route marker on its own line, pages will render empty", LAYOUT);
        }

        cachedLayout = layout;
        return layout;
    }

    /** Substitutes a whole marker line, treating the replacement literally. */
    private static String replace(String source, Pattern marker, String replacement) {
        return marker.matcher(source).replaceAll(Matcher.quoteReplacement(replacement));
    }

    /**
     * Warns when a component ends its script block before the end of the file.
     *
     * <p>The HTML parser closes a script element at the first {@code </script} it sees and
     * does not care that it sits inside a string or a comment. A component that spells the
     * sequence out mid-file therefore stops being JavaScript at that point: the rest lands on
     * the page as text, the browser reports a syntax error, and any markup further down - a
     * stylesheet especially - is applied for real. That failure is silent on the server and
     * looks nothing like its cause in the browser, which is exactly why it is checked here.
     *
     * <p>The fix in a component is to write the tag with an escape, {@code \u005Cu003c/script>},
     * which the parser does not recognise while JavaScript still reads it as the same string.
     */
    private static void warnAboutEarlyScriptEnd(String file, String source) {
        int last = source.lastIndexOf("</script");

        if (last < 0) {
            return;
        }

        int first = source.indexOf("</script");

        if (first == last) {
            return;
        }

        long line = source.chars().limit(first).filter(c -> c == '\n').count() + 1;

        logger.error("{} spells out a closing script tag on line {}, before the end of the file."
                + " Everything after it is served as text instead of JavaScript."
                + " Write it as \\u003c/script> instead.", file, line);
    }

    /** What a page needs beside the shared components. */
    private static String pageComponents(Context ctx, String component) throws IOException {
        UserSession session = Auth.current(ctx);
        boolean isStaff = AdminRoutes.isStaff(session);

        StringBuilder builder = new StringBuilder();

        // Staff components & views:
        // Admin components (admin-shell, admin-action-dialog) and admin subviews are
        // served ONLY to authenticated staff accounts on admin routes.
        if (isStaff && component != null && component.startsWith("admin-")) {
            builder.append(adminSharedComponents());
            builder.append(adminViews());
            builder.append(fromPlugin(pluginStaffComponents));
        } else if (component != null) {
            // For ordinary routes, serve ONLY the single view required by the active page.
            // Other pages (e.g. reset-password, verify, admin) are never leaked into the page.
            String viewContent = viewComponent(component);
            if (viewContent != null) {
                builder.append(viewContent);
            }
        }

        return builder.toString();
    }

    private static boolean isAdminFile(String file) {
        return file.startsWith("components/admin-") || file.startsWith("views/admin-")
                || file.contains("/admin-") || file.startsWith("admin-");
    }

    private static boolean isViewFile(String file) {
        return file.startsWith("views/") || file.contains("/views/");
    }

    private static String publicSharedComponents() throws IOException {
        if (!devMode && cachedPublicShared != null) {
            return cachedPublicShared;
        }

        StringBuilder builder = new StringBuilder();
        for (String file : componentFiles()) {
            if (!isViewFile(file) && !isAdminFile(file)) {
                appendFile(builder, file);
            }
        }

        String result = builder.toString();
        if (!devMode) {
            cachedPublicShared = result;
        }
        return result;
    }

    private static String adminSharedComponents() throws IOException {
        if (!devMode && cachedAdminShared != null) {
            return cachedAdminShared;
        }

        StringBuilder builder = new StringBuilder();
        for (String file : componentFiles()) {
            if (!isViewFile(file) && isAdminFile(file)) {
                appendFile(builder, file);
            }
        }

        String result = builder.toString();
        if (!devMode) {
            cachedAdminShared = result;
        }
        return result;
    }

    private static String adminViews() throws IOException {
        if (!devMode && cachedAdminViews != null) {
            return cachedAdminViews;
        }

        StringBuilder builder = new StringBuilder();
        for (String file : componentFiles()) {
            if (isViewFile(file) && isAdminFile(file)) {
                appendFile(builder, file);
            }
        }

        String result = builder.toString();
        if (!devMode) {
            cachedAdminViews = result;
        }
        return result;
    }

    private static String viewComponent(String componentName) throws IOException {
        if (!devMode && cachedViews.containsKey(componentName)) {
            return cachedViews.get(componentName);
        }

        String targetFile = null;
        for (String file : componentFiles()) {
            if (isViewFile(file)) {
                String name = extractComponentName(file);
                if (componentName.equals(name)) {
                    targetFile = file;
                    break;
                }
            }
        }

        if (targetFile == null) {
            for (String file : componentFiles()) {
                if (extractComponentName(file).equals(componentName)) {
                    targetFile = file;
                    break;
                }
            }
        }

        if (targetFile == null) {
            return null;
        }

        StringBuilder builder = new StringBuilder();
        appendFile(builder, targetFile);

        // Include view-scoped subcomponents (views/<componentName>/*.vue) only for this view.
        String subPrefix = "views/" + componentName + "/";
        for (String file : componentFiles()) {
            if (file.startsWith(subPrefix)) {
                appendFile(builder, file);
            }
        }

        String result = builder.toString();

        if (!devMode) {
            cachedViews.put(componentName, result);
        }
        return result;
    }

    private static String extractComponentName(String file) {
        int slash = file.lastIndexOf('/');
        int dot = file.lastIndexOf('.');
        int start = (slash >= 0) ? slash + 1 : 0;
        int end = (dot > start) ? dot : file.length();
        return file.substring(start, end);
    }

    static String stripComments(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        // Only strip HTML comments outside <script> blocks; regex JS comment stripping corrupts URLs and literals.
        java.util.regex.Matcher scriptMatcher = java.util.regex.Pattern
                .compile("(?is)<script\\b[^>]*>.*?</script>").matcher(text);
        StringBuilder out = new StringBuilder(text.length());
        int pos = 0;
        while (scriptMatcher.find()) {
            out.append(HTML_COMMENT.matcher(text.substring(pos, scriptMatcher.start())).replaceAll(""));
            out.append(scriptMatcher.group());
            pos = scriptMatcher.end();
        }
        out.append(HTML_COMMENT.matcher(text.substring(pos)).replaceAll(""));
        return MULTI_NEWLINES.matcher(out.toString()).replaceAll("\n\n");
    }

    private static void appendFile(StringBuilder builder, String file) throws IOException {
        String source = readFile(file);
        warnAboutEarlyScriptEnd(file, source);
        builder.append(stripComments(source)).append('\n');
    }

    /** Every .vue file under the vue root, as paths relative to that root. */
    private static List<String> componentFiles() throws IOException {
        if (devMode && Files.isDirectory(DEV_ROOT)) {
            return collect(DEV_ROOT);
        }

        URL url = KonekoVue.class.getResource(CLASSPATH_ROOT);

        if (url == null) {
            throw new IOException("The " + CLASSPATH_ROOT + " directory is missing from the classpath");
        }

        URI uri;

        try {
            uri = url.toURI();
        } catch (URISyntaxException e) {
            throw new IOException("Could not read " + CLASSPATH_ROOT, e);
        }

        if (!"jar".equals(uri.getScheme())) {
            return collect(Paths.get(uri));
        }

        // Running from the shaded jar: mount it as a filesystem to list it. The
        // filesystem is left open on purpose, the result is cached anyway.
        FileSystem fs;

        try {
            fs = FileSystems.newFileSystem(uri, Map.of());
        } catch (FileSystemAlreadyExistsException e) {
            fs = FileSystems.getFileSystem(uri);
        }

        return collect(fs.getPath(CLASSPATH_ROOT));
    }

    private static List<String> collect(Path root) throws IOException {
        try (Stream<Path> files = Files.walk(root)) {
            List<String> names = new ArrayList<>();

            files.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".vue"))
                    .forEach(path -> names.add(root.relativize(path).toString().replace('\\', '/')));

            // Components before views, so the shared pieces are defined first.
            names.sort(String::compareTo);
            return names;
        } catch (UncheckedIOException e) {
            throw new IOException("Could not list the vue files", e);
        }
    }

    private static String readFile(String relative) throws IOException {
        if (devMode) {
            Path path = DEV_ROOT.resolve(relative);

            if (Files.isRegularFile(path)) {
                return Files.readString(path, StandardCharsets.UTF_8);
            }
        }

        try (InputStream in = KonekoVue.class.getResourceAsStream(CLASSPATH_ROOT + "/" + relative)) {
            if (in == null) {
                throw new IOException("Missing vue resource: " + relative);
            }

            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
