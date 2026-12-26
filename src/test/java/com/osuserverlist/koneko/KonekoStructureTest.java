package com.osuserverlist.koneko;

import com.osuserverlist.koneko.vue.KonekoVue;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class KonekoStructureTest {

    @Test
    void splitStylesheetsExistAndAreVersionHashedInLayout() throws Exception {
        List<String> sheets = List.of(
                "/css/koneko-base.css",
                "/css/koneko-pages.css",
                "/css/koneko-settings.css",
                "/css/koneko-admin.css",
                "/css/koneko-features.css",
                "/css/koneko-responsive.css"
        );

        String layout = Files.readString(Path.of("src/main/resources/vue/layout.html"));
        for (String sheet : sheets) {
            assertTrue(Files.isRegularFile(Path.of("src/main/resources/public" + sheet)),
                    "Missing stylesheet: " + sheet);
            assertTrue(layout.contains(sheet + "?v="),
                    "layout.html missing stylesheet link: " + sheet);
        }

        // Verify koneko.css compatibility shim imports all 6 in exact order
        String shim = Files.readString(Path.of("src/main/resources/public/css/koneko.css"));
        int last = -1;
        for (String sheet : sheets) {
            int idx = shim.indexOf("@import url(\"" + sheet + "\");");
            assertTrue(idx > last, "koneko.css shim missing or out-of-order import: " + sheet);
            last = idx;
        }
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
        assertTrue(settings.contains("settings-crop-dialog"));
        assertTrue(settings.contains("settings-2fa-card"));

        String home = (String) viewComponent.invoke(null, "home-view");
        assertNotNull(home);
        assertFalse(home.contains("settings-crop-dialog"));
        assertFalse(home.contains("settings-2fa-card"));
    }
}
