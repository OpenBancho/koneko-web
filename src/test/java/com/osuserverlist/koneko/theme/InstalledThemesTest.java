package com.osuserverlist.koneko.theme;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class InstalledThemesTest {

    @TempDir
    Path folder;

    private InstalledThemes themes;

    @BeforeEach
    void open() {
        themes = new InstalledThemes(folder.resolve("themes"));
    }

    @Test
    void installsUpdatesAndRemoves() throws Exception {
        assertEquals(List.of(), themes.list());

        themes.save(Map.of("id", "night", "version", "1"), new byte[] { 1 }, "webp");
        themes.save(Map.of("id", "night", "version", "2"), new byte[] { 2 }, "png");
        assertEquals("2", themes.get("night").get("version"));
        // The picture of the old version is gone, or it would hide the new one.
        assertArrayEquals(new byte[] { 2 }, Files.readAllBytes(themes.image("night")));

        themes.remove("night");
        assertEquals(List.of(), themes.list());
        assertNull(themes.image("night"));
        assertThrows(IllegalArgumentException.class, () -> themes.remove("night"));
    }

    @Test
    void aBrokenFileDoesNotHideTheOthers() throws Exception {
        themes.save(Map.of("id", "good"), null, null);
        Files.writeString(folder.resolve("themes/broken.json"), "{");
        Files.writeString(folder.resolve("themes/other-name.json"), "{\"id\":\"good\"}");
        assertEquals(List.of(Map.of("id", "good")), themes.list());
    }

    @Test
    void anIdCannotLeaveTheFolder() throws Exception {
        Files.write(folder.resolve("secret.png"), new byte[] { 1 });
        assertNull(themes.image("../secret"));
        for (String id : List.of("../x", "a/b", "", "a.b", "C:x")) {
            assertThrows(IllegalArgumentException.class, () -> themes.save(Map.of("id", id), null, null), id);
        }
        assertThrows(IllegalArgumentException.class, () -> themes.save(Map.of("id", "x"), new byte[] { 1 }, "/../../y"));
    }
}
