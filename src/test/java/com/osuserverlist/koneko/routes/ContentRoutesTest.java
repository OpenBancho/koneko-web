package com.osuserverlist.koneko.routes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.osuserverlist.koneko.docs.Markdown;

class ContentRoutesTest {

    @Test
    void anIdBecomesOneEncodedPath() {
        assertEquals("/api/v2/news/first-post", ContentRoutes.itemPath("news", "first-post"));
        assertEquals("/api/v2/changelog/stable/2026.12.1", ContentRoutes.itemPath("changelog", "stable/2026.12.1"));
        assertEquals("/api/v2/wiki/en/Rules/Chat%20%28short%29", ContentRoutes.itemPath("wiki", "Rules/Chat (short)"));
        assertEquals("/api/v2/beatmaps/packs/S1", ContentRoutes.itemPath("packs", "S1"));
    }

    @Test
    void anIdCannotLeaveItsPlace() {
        for (String id : new String[] { null, "", "..", "a/..", "../users/1", "a//b", "/a", "a/", "a?b=1", "a#b", "a%2fb",
                "a\\b", "a\nb", "x".repeat(201) }) {
            assertNull(ContentRoutes.itemPath("wiki", id), String.valueOf(id));
        }

        assertNull(ContentRoutes.itemPath("news", "a/b"));
        assertNull(ContentRoutes.itemPath("packs", "S1/download"));
        assertNull(ContentRoutes.itemPath("changelog", "stable"));
        assertNull(ContentRoutes.itemPath("users", "1"));
        assertNull(ContentRoutes.itemPath(null, "1"));
    }

    @Test
    void aDocumentReachesThePageAsEscapedHtml() throws Exception {
        JsonNode body = ContentRoutes.rendered(new ObjectMapper().readTree(
                "{\"title\":\"T\",\"content\":\"# Hi\\n<script>alert(1)</script>\"}"), "content");

        assertEquals("T", body.path("title").asText());
        assertFalse(body.has("content"));
        assertTrue(body.path("html").asText().contains("<h1>Hi</h1>"));
        assertTrue(body.path("html").asText().contains("&lt;script&gt;"));
    }

    @Test
    void onlyOrdinaryPicturesAreShown() {
        assertTrue(Markdown.render("![A map](https://example.org/a.png)")
                .contains("<img src=\"https://example.org/a.png\" alt=\"A map\""));
        assertFalse(Markdown.render("![x](javascript:alert(1))").contains("<img"));

        String broken = Markdown.render("![\" onerror=\"alert(1)](https://example.org/a.png)");

        assertFalse(broken.contains("\" onerror="), broken);
    }
}
