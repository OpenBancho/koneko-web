package com.osuserverlist.koneko;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.osuserverlist.koneko.api.FastCache;
import com.osuserverlist.koneko.vue.KonekoVue;

class StabilityFixesTest {

    @Test
    void fastCacheEvictsOldestEntriesInsteadOfWipingAll() {
        FastCache.configure(60, 60);
        AtomicInteger loads = new AtomicInteger();

        for (int i = 0; i < 512; i++) {
            String val = "v" + i;
            assertEquals(val, FastCache.get("k" + i, () -> {
                loads.incrementAndGet();
                return val;
            }));
        }

        // Adding entry 513 triggers purge; oldest 25% (k0..k127) are evicted while newest survive.
        FastCache.get("k512", () -> "v512");

        int loadsBefore = loads.get();
        assertEquals("v511", FastCache.get("k511", () -> {
            loads.incrementAndGet();
            return "reloaded";
        }));
        assertEquals("v512", FastCache.get("k512", () -> {
            loads.incrementAndGet();
            return "reloaded";
        }));
        assertEquals(loadsBefore, loads.get(), "Most recent entries should remain cached after purge");

        assertEquals("reloaded", FastCache.get("k0", () -> {
            loads.incrementAndGet();
            return "reloaded";
        }));
        assertEquals(loadsBefore + 1, loads.get(), "Oldest entry should have been evicted");

        // Verify the remaining 383 untouched entries in k1..k510 survived (iterate high->low so reloads of evicted keys do not trigger a second purge).
        int survived = 0;
        for (int i = 510; i >= 1; i--) {
            int before = loads.get();
            FastCache.get("k" + i, () -> {
                loads.incrementAndGet();
                return "reloaded";
            });
            if (loads.get() == before) {
                survived++;
            }
        }
        assertEquals(383, survived, "Expected 383 of k1..k510 to remain cached (total 385 with k511/k512)");
    }

    @Test
    void playersViewTemplateExistsAndRegistersComponent() throws Exception {
        Path view = Path.of("src", "main", "resources", "vue", "views", "players-view.vue");
        assertTrue(Files.isRegularFile(view), "players-view.vue must exist for /players route");
        String content = Files.readString(view);
        assertNotNull(content);
        assertTrue(content.contains("id=\"players-view\""));
        assertTrue(content.contains("app.component(\"players-view\""));
        assertTrue(content.contains("search_players"));
    }

    @Test
    void stripCommentsPreservesScriptLiteralsAndUrls() throws Exception {
        var method = KonekoVue.class.getDeclaredMethod("stripComments", String.class);
        method.setAccessible(true);
        String input = "<!-- remove me --><template><div>hi</div></template>\n"
                + "<script>const u = \"https://example.com\"; const s = \"/* keep */\";</script>";
        String out = (String) method.invoke(null, input);
        assertTrue(!out.contains("remove me"), "HTML comment outside script should be stripped");
        assertTrue(out.contains("https://example.com"), "URL inside script must be preserved");
        assertTrue(out.contains("/* keep */"), "Block-comment-like string inside script must be preserved");
    }
}
