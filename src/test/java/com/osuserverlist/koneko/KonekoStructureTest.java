package com.osuserverlist.koneko;

import com.osuserverlist.koneko.vue.KonekoVue;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class KonekoStructureTest {

    /** The order is the cascade: what a page needs of its own comes after the parts all pages share. */
    private static final List<String> SHEETS = List.of("tokens", "base", "layout", "controls", "components", "nav",
            "home", "rankings", "profile", "beatmaps", "scores", "content", "account", "spectate", "staff", "daily",
            "theme", "touch");

    private static final Path CSS = Path.of("src/main/resources/public/css");

    @Test
    void stylesheetsAreLinkedInOrder() throws Exception {
        String layout = Files.readString(Path.of("src/main/resources/vue/layout.html"));
        String all = Files.readString(CSS.resolve("koneko.css"));
        int inLayout = -1;
        int inAll = -1;

        for (String sheet : SHEETS) {
            assertTrue(Files.isRegularFile(CSS.resolve(sheet + ".css")), "Missing stylesheet: " + sheet);

            int link = layout.indexOf("\"/css/" + sheet + ".css?v=");
            assertTrue(link > inLayout, "layout.html: missing or out of order: " + sheet);
            inLayout = link;

            int line = all.indexOf("@import url(\"/css/" + sheet + ".css\");");
            assertTrue(line > inAll, "koneko.css: missing or out of order: " + sheet);
            inAll = line;
        }

        try (var files = Files.list(CSS)) {
            List<String> unknown = files.map(file -> file.getFileName().toString())
                    .filter(name -> name.endsWith(".css") && !name.equals("koneko.css"))
                    .filter(name -> !SHEETS.contains(name.replace(".css", ""))).toList();
            assertEquals(List.of(), unknown, "Not linked anywhere");
        }
    }

    /** A rule in two files is how one page starts to look different from the others, and nobody finds out why. */
    @Test
    void everySelectorBelongsToOneStylesheet() throws Exception {
        Map<String, String> owner = new HashMap<>();
        List<String> twice = new ArrayList<>();

        for (String sheet : SHEETS) {
            for (String selector : topLevelSelectors(css(sheet))) {
                String other = owner.putIfAbsent(selector, sheet);
                if (other != null && !other.equals(sheet)) {
                    twice.add(selector + " (" + other + ", " + sheet + ")");
                }
            }
        }

        assertEquals(List.of(), twice);
    }

    /** Colours, text sizes and distances come from tokens.css, and a name that is not there is a typo. */
    @Test
    void stylesheetsUseTheTokens() throws Exception {
        String everything = "";
        try (var files = Files.walk(Path.of("src/main/resources"))) {
            for (Path file : files.filter(f -> f.toString().matches(".*\\.(css|vue|html)")).toList()) {
                everything += Files.readString(file);
            }
        }

        Set<String> known = new HashSet<>();
        Matcher definition = Pattern.compile("(--[\\w-]+)[\"']?\\s*[:\\]]").matcher(everything);
        while (definition.find()) {
            known.add(definition.group(1));
        }

        List<String> wrong = new ArrayList<>();
        for (String sheet : SHEETS) {
            Matcher use = Pattern.compile("var\\((--[\\w-]+)\\s*\\)").matcher(css(sheet));
            while (use.find()) {
                if (!known.contains(use.group(1))) {
                    wrong.add(sheet + ": " + use.group(1));
                }
            }

            if (sheet.equals("tokens")) {
                continue;
            }

            // Display sizes above the scale are fine, everything a player reads is on it.
            Matcher size = Pattern.compile("font-size:\\s*(?:0?\\.\\d+rem|1rem|\\d+px)").matcher(css(sheet));
            while (size.find()) {
                wrong.add(sheet + ": " + size.group());
            }

            Matcher gap = Pattern.compile("(?<![\\w-])(?:row-|column-)?gap:[^;]*?(?<![\\w.-])([4-9]|\\d{2,})px").matcher(css(sheet));
            while (gap.find()) {
                wrong.add(sheet + ": " + gap.group());
            }
        }

        assertEquals(List.of(), wrong);
    }

    private static String css(String sheet) throws Exception {
        return Files.readString(CSS.resolve(sheet + ".css")).replaceAll("(?s)/\\*.*?\\*/", "");
    }

    private static List<String> topLevelSelectors(String css) {
        List<String> found = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        int depth = 0;

        for (char c : css.toCharArray()) {
            if (c == '{') {
                String selectors = text.toString().strip().replaceAll("\\s+", " ");
                if (depth == 0 && !selectors.startsWith("@")) {
                    for (String one : selectors.split(",(?![^(]*\\))")) {
                        found.add(one.strip());
                    }
                }
                depth++;
                text.setLength(0);
            } else if (c == '}') {
                depth--;
                text.setLength(0);
            } else if (c == ';') {
                text.setLength(0);
            } else {
                text.append(c);
            }
        }

        return found;
    }

    @Test
    void splitSpectateScriptsExistAndAreReferencedInOrder() throws Exception {
        List<String> scripts = List.of(
                "/js/spectate-map.js",
                "/js/spectate-skin.js",
                "/js/spectate-render.js",
                "/js/spectate-player.js"
        );

        String view = Files.readString(Path.of("src/main/resources/vue/views/spectate-view.vue"));
        int last = -1;
        for (String script : scripts) {
            assertTrue(Files.isRegularFile(Path.of("src/main/resources/public" + script)),
                    "Missing script: " + script);
            int idx = view.indexOf(script + "?v=");
            assertTrue(idx > last, "spectate-view.vue missing or out-of-order script: " + script);
            last = idx;
        }
    }

    @Test
    void viewScopedSubcomponentsOnlyLoadForTheirOwningView() throws Exception {
        KonekoVue.configure(false);
        Method viewComponent = KonekoVue.class.getDeclaredMethod("viewComponent", String.class);
        viewComponent.setAccessible(true);

        String settings = (String) viewComponent.invoke(null, "settings-view");
        assertNotNull(settings);
        assertTrue(settings.contains("settings-2fa-card"));

        // Used by the clan page as well, so it has to be a shared component: one below views/settings-view/ exists only there.
        assertNotNull(getClass().getResource("/vue/components/settings-crop-dialog.vue"));

        String home = (String) viewComponent.invoke(null, "home-view");
        assertNotNull(home);
        assertFalse(home.contains("settings-2fa-card"));
    }
}
