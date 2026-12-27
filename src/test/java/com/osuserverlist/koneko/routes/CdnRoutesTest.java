package com.osuserverlist.koneko.routes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

class CdnRoutesTest {

    @Test
    void nothingInTheLayoutIsLeftOnACdn() throws Exception {
        String layout;
        try (var in = CdnRoutes.class.getResourceAsStream("/vue/layout.html")) {
            layout = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        String local = CdnRoutes.local(layout);

        assertFalse(Pattern.compile("(href|src)=\"https://|url\\(\"?https://").matcher(local).find());
        Matcher files = Pattern.compile("\"/cdn/([^\"]+)\"").matcher(local);
        int found = 0;
        while (files.find()) {
            assertTrue(CdnRoutes.allowed(files.group(1)), files.group(1));
            found++;
        }
        assertEquals(6, found);
    }

    @Test
    void onlyTheKnownFilesAreFetched() {
        assertTrue(CdnRoutes.allowed("cdn.jsdelivr.net/npm/flag-icons@7.2.3/flags/4x3/de.svg"));
        assertFalse(CdnRoutes.allowed("cdn.jsdelivr.net/npm/other@1/x.js"));
        assertFalse(CdnRoutes.allowed("cdn.jsdelivr.net/npm/flag-icons@7.2.3/css/../../other@1/x.js"));
        assertFalse(CdnRoutes.allowed("example.com/unpkg.com/vue@3.5.13/dist/vue.global.prod.js"));
    }
}
