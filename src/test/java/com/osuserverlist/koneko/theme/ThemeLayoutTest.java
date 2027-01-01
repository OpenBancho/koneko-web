package com.osuserverlist.koneko.theme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ThemeLayoutTest {

    private static final Path RESOURCES = Path.of("src/main/resources");

    @Test
    void onlyKnownChoicesAreKept() {
        assertEquals(Map.of("nav", "side"), ThemeLayout.layout(Map.of("nav", "side", "cards", "filled", "width", "\"><script>", "other", "x")));
        assertEquals(Map.of(), ThemeLayout.layout("side"));
        assertEquals(" data-nav=\"side\" data-font=\"mono\"", ThemeLayout.attributes(Map.of("font", "mono", "nav", "side")));
    }

    @Test
    @SuppressWarnings("unchecked")
    void aPageKeepsBlocksTheThemeDoesNotKnow() {
        Map<String, Object> pages = ThemeLayout.pages(Map.of(
                "home", Map.of("order", List.of("scores", "nothing", "scores", "hero"), "hidden", List.of("clans", "nothing")),
                "elsewhere", Map.of("order", List.of("x"))));
        assertEquals(Set.of("home"), pages.keySet());

        Map<String, List<String>> home = (Map<String, List<String>>) pages.get("home");
        assertEquals(List.of("scores", "hero"), home.get("order").subList(0, 2));
        assertEquals(ThemeLayout.PAGES.getFirst().blocks().size(), home.get("order").size());
        assertEquals(List.of("clans"), home.get("hidden"));
    }

    @Test
    void theUsualOrderIsNotWrittenDown() {
        List<String> usual = ThemeLayout.PAGES.getFirst().blocks().stream().map(ThemeLayout.Choice::id).toList();
        assertEquals(Map.of(), ThemeLayout.pages(Map.of("home", Map.of("order", usual, "hidden", List.of()))));
    }

    /** A choice nobody implements would be a button in the editor that does nothing. */
    @Test
    void everyChoiceChangesSomething() throws Exception {
        String css = Files.readString(RESOURCES.resolve("public/css/theme.css"));
        String views;
        try (var files = Files.walk(RESOURCES.resolve("vue"))) {
            views = files.filter(Files::isRegularFile).map(ThemeLayoutTest::read).collect(Collectors.joining());
        }
        for (ThemeLayout.Option option : ThemeLayout.OPTIONS) {
            option.choices().stream().skip(1).forEach(choice -> assertTrue(
                    css.contains("[data-" + option.id() + "=\"" + choice.id() + "\"]")
                            || views.matches("(?s).*themeLayout\\(\"" + option.id() + "\"\\) [!=]== \"" + choice.id() + "\".*"),
                    option.id() + "=" + choice.id()));
        }
        // And the blocks are the ones the pages have.
        for (ThemeLayout.Page page : ThemeLayout.PAGES) {
            String view = read(RESOURCES.resolve("vue/views/" + page.id() + "-view.vue"));
            page.blocks().forEach(block -> assertTrue(view.contains(block.id()), page.id() + ": " + block.id()));
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @Test
    void coloursAndStylesheetAreInTheHead() {
        Map<String, Object> theme = Map.of("css_variables", Map.of("--accent", "#fff"), "custom_css", "a::after{content:\"</style><b>\"}");

        assertEquals("<style id=\"koneko-theme-css\">:root:root {--accent:#fff;}\na::after{content:\"<\\/style><b>\"}\n</style>",
                ThemeService.head(theme, true));
        assertEquals("<style id=\"koneko-theme-css\">:root:root {--accent:#fff;}\n</style>", ThemeService.head(theme, false));
        assertEquals("", ThemeService.head(Map.of(), true));
    }

    @ParameterizedTest
    @ValueSource(strings = { "/login", "/Login", "/register", "/settings", "/reset-password", "/verify", "/admin/verify", "/admin/themes", "/admin/theme-editor" })
    void noStylesheetNextToAPassword(String path) throws Exception {
        assertFalse(ThemeService.stylesheetAllowed(path));
        // The browser keeps the same list for a preview.
        String list = read(RESOURCES.resolve("vue/components/theme-runtime.vue")).replaceAll("(?s).*return /\\^\\\\/\\((.*?)\\)/\\.test.*", "$1").replace("\\/", "/");
        assertTrue(path.toLowerCase(java.util.Locale.ROOT).matches("/(" + list + ").*"), list);
    }

    @Test
    void stylesheetElsewhere() {
        assertTrue(ThemeService.stylesheetAllowed("/"));
        assertTrue(ThemeService.stylesheetAllowed("/u/3"));
        assertTrue(ThemeService.stylesheetAllowed("/admin/players"));
    }

    @Test
    void onlyOwnThemesAreDeletedHere() {
        assertThrows(IllegalArgumentException.class, () -> ThemeService.removeOwn("arcade-neon", "staff"));
        assertThrows(IllegalArgumentException.class, () -> ThemeService.saveOwn(Map.of("name", " "), true, "staff"));
        assertThrows(IllegalArgumentException.class, () -> ThemeService.saveOwn(Map.of("name", "x".repeat(61)), true, "staff"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "a{background:u\\72l(//evil.example/a)}", "@im/**/port 'x';", "a{background:image-set(\"https://evil.example/a\" 1x)}",
            "a{background:url(ws://evil.example)}", "a{background:url(\\2f\\2f evil.example)}" })
    void otherSpellingsAreRefusedToo(String css) {
        assertThrows(IllegalArgumentException.class, () -> ThemeSecurity.requireSafeCss(css));
    }
}
