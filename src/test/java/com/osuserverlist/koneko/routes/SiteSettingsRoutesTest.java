package com.osuserverlist.koneko.routes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

class SiteSettingsRoutesTest {

    private static String type(String bytes) {
        return SiteSettingsRoutes.typeOf(bytes.getBytes(StandardCharsets.ISO_8859_1));
    }

    @Test
    void theBytesDecideWhatAFileIs() {
        assertEquals("png", type("\u0089PNG\r\n\u001a\n...."));
        assertEquals("jpg", type("\u00ff\u00d8\u00ff\u00e0"));
        assertEquals("gif", type("GIF89a"));
        assertEquals("webp", type("RIFF1234WEBPVP8 "));
        assertEquals("mp4", type("\0\0\0 ftypisom"));
        for (String bad : new String[] { "", "PNG", "<svg xmlns=", "<html>", "RIFF1234WAVE", "GIF" }) {
            assertNull(type(bad), bad);
        }
    }
}
