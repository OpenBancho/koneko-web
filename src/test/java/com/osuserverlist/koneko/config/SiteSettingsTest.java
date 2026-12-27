package com.osuserverlist.koneko.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

class SiteSettingsTest {

    private static JsonNode json(String text) throws Exception {
        return new ObjectMapper().readTree(text);
    }

    private static void refused(String text) {
        assertThrows(SiteSettings.Invalid.class, () -> SiteSettings.change(new SiteConfig(), json(text)), text);
    }

    @Test
    void onlyWhatWasSentChanges() throws Exception {
        SiteConfig before = new SiteConfig();
        before.getLinks().setGithub("https://example.com/code");
        before.getPlugins().setDisabled(List.of("a-plugin"));

        SiteConfig after = SiteSettings.change(before, json("""
                {"server":{"name":" Night Owls ","profile_banner":"https://example.com/b.png"},
                 "links":{"discord":"https://discord.gg/abc"},"home":{"show_stats":false,"hero_image":"/logo.mp4","logo_only":true},
                 "plugins":{"enabled":false}}"""));

        assertEquals("Night Owls", after.getServer().getName());
        assertEquals("https://example.com/b.png", after.getServer().getProfileBanner());
        assertEquals("https://discord.gg/abc", after.getLinks().getDiscord());
        assertEquals("https://example.com/code", after.getLinks().getGithub());
        assertFalse(after.getHome().isShowStats());
        assertFalse(before.getHome().isLogoOnly());
        assertTrue(after.getHome().isLogoOnly());
        assertTrue(after.getHome().isShowLeaderboard());
        // The plugin switch is the way back in after a bad jar and must not be reachable from here.
        assertTrue(after.getPlugins().isEnabled());
        assertEquals(List.of("a-plugin"), after.getPlugins().getDisabled());
        assertEquals("Koneko", before.getServer().getName());

        // What is written can be read again, and holds no plugin settings.
        JsonNode written = SiteSettings.view(after);
        assertFalse(written.has("plugins"));
        assertEquals(written, SiteSettings.view(SiteSettings.merge(before, written, false)));
    }

    @Test
    void pagesForEveryoneAreNotKept() throws Exception {
        SiteConfig limited = SiteSettings.change(new SiteConfig(), json("""
                {"frontend":{"pages":{"/support":"members","/news":"nobody","/wiki":"everyone"},"comments":false}}"""));
        assertEquals(java.util.Map.of("/support", "members", "/news", "nobody"), limited.getFrontend().getPages());
        assertFalse(limited.getFrontend().isComments());

        SiteConfig opened = SiteSettings.change(limited, json("{\"frontend\":{\"pages\":{\"/news\":\"everyone\"}}}"));
        assertEquals(java.util.Map.of("/support", "members"), opened.getFrontend().getPages());
    }

    @Test
    void wrongValuesAreRefused() {
        for (String text : List.of(
                "[]", "{\"server\":null}", "{\"server\":{\"name\":null}}", "{\"server\":{\"name\":\" \"}}",
                "{\"server\":{\"name\":\"" + "a".repeat(41) + "\"}}",
                "{\"links\":{\"discord\":\"javascript:alert(1)\"}}", "{\"links\":{\"discord\":\"/me\"}}",
                "{\"home\":{\"hero_image\":\"https://example.com/a')b\"}}", "{\"home\":{\"logo_image\":\"//example.com/a.png\"}}",
                "{\"home\":{\"leaderboard_size\":0}}", "{\"home\":{\"leaderboard_size\":\"many\"}}",
                "{\"home\":{\"leaderboard_mode\":9}}", "{\"frontend\":{\"pages\":{\"/news\":\"friends\"}}}",
                "{\"frontend\":{\"pages\":{\"news\":\"members\"}}}", "{\"frontend\":{\"pages\":{\"/u\":\"nobody\"}}}")) {
            refused(text);
        }
    }
}
