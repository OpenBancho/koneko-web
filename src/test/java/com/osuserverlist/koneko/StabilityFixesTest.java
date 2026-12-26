package com.osuserverlist.koneko;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.osuserverlist.koneko.api.FastCache;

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

        // Adding entry 513 triggers purge; newest entries must still be cached.
        FastCache.get("k512", () -> "v512");

        int loadsBefore = loads.get();
        assertEquals("v511", FastCache.get("k511", () -> {
            loads.incrementAndGet();
            return "reloaded";
        }));
        assertEquals(loadsBefore, loads.get(), "Most recent entry should remain cached after purge");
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
}
