package com.osuserverlist.koneko.routes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.osuserverlist.koneko.api.TokenPair;
import com.osuserverlist.koneko.vue.KonekoVue;

class Wave1RoutesTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void commentQueryForwardsValidPageAndDropsInvalidOnes() {
        Map<String, String> valid = ContentRoutes.commentQuery("beatmapset", "42", null, "new", "3");
        assertNotNull(valid);
        assertEquals("3", valid.get("page"));
        assertEquals("beatmapset", valid.get("commentable_type"));
        assertEquals("42", valid.get("commentable_id"));

        Map<String, String> badPage = ContentRoutes.commentQuery("beatmapset", "42", null, "top", "1;drop");
        assertNotNull(badPage);
        assertFalse(badPage.containsKey("page"));

        Map<String, String> tooLongPage = ContentRoutes.commentQuery("beatmapset", "42", null, "top", "123456");
        assertNotNull(tooLongPage);
        assertFalse(tooLongPage.containsKey("page"));

        assertNull(ContentRoutes.commentQuery("other", "42", null, null, "2"));
        assertNull(ContentRoutes.commentQuery("beatmapset", "abc", null, null, "2"));
    }

    @Test
    void standardOsuRedirectTargetsMatchExpectedPaths() throws Exception {
        assertEquals("/u/123", ViewRoutes.userRedirectTarget("123"));
        assertEquals("/u/Some%20Player", ViewRoutes.userRedirectTarget("Some Player"));
        assertNull(ViewRoutes.userRedirectTarget("../admin"));
        assertNull(ViewRoutes.userRedirectTarget(""));

        assertEquals("/beatmapsets/99", ViewRoutes.beatmapsetRedirectTarget("99"));
        assertNull(ViewRoutes.beatmapsetRedirectTarget("99abc"));

        JsonNode mapBody = MAPPER.readTree("{\"status\":\"success\",\"map\":{\"id\":555,\"set_id\":123}}");
        assertEquals("/beatmapsets/123#555", ViewRoutes.beatmapRedirectTarget(mapBody, "555"));
        assertNull(ViewRoutes.beatmapRedirectTarget(MAPPER.readTree("{\"map\":{}}"), "555"));
        assertNull(ViewRoutes.beatmapRedirectTarget(mapBody, "not-a-number"));
    }

    @Test
    void openGraphMetaEscapesHtmlAndSwitchesTwitterCard() throws Exception {
        var method = KonekoVue.class.getDeclaredMethod("renderMetaTags", KonekoVue.PageMeta.class, String.class);
        method.setAccessible(true);

        String escaped = (String) method.invoke(null,
                new KonekoVue.PageMeta("A \"<b>'&", "desc <script>", "/img/cover/1/cover.webp", "music.song"),
                "TestSite");

        assertTrue(escaped.contains("og:title\" content=\"A &quot;&lt;b&gt;&#39;&amp;\""));
        assertTrue(escaped.contains("og:description\" content=\"desc &lt;script&gt;\""));
        assertTrue(escaped.contains("og:image\" content=\"/img/cover/1/cover.webp\""));
        assertTrue(escaped.contains("og:type\" content=\"music.song\""));
        assertTrue(escaped.contains("twitter:card\" content=\"summary_large_image\""));
        assertFalse(escaped.contains("<script>"));

        String fallback = (String) method.invoke(null, null, "MyServer");
        assertTrue(fallback.contains("og:title\" content=\"MyServer\""));
        assertTrue(fallback.contains("og:type\" content=\"website\""));
        assertTrue(fallback.contains("twitter:card\" content=\"summary\""));
    }

    @Test
    void pendingTwoFactorChallengeIsSingleUse() {
        TokenPair pair = new TokenPair("acc", "ref", "identify profile", 3600, 86400);
        String challenge = AuthRoutes.createPendingLogin(7, "Alice", 3, pair);

        assertNotNull(challenge);
        AuthRoutes.PendingLogin pending = AuthRoutes.getPendingLogin(challenge);
        assertNotNull(pending);
        assertEquals(7, pending.userId());
        assertEquals("Alice", pending.username());

        assertNotNull(AuthRoutes.consumePendingLogin(challenge, pending));
        assertNull(AuthRoutes.getPendingLogin(challenge));
        assertNull(AuthRoutes.consumePendingLogin(challenge, pending));
    }

    @Test
    void loginTakesAuthenticatorAndBackupCodes() {
        assertEquals("123456", AuthRoutes.loginCode("123 456"));
        assertEquals("ABCD2345", AuthRoutes.loginCode("abcd-2345"));
        assertNull(AuthRoutes.loginCode("12345"));
        assertNull(AuthRoutes.loginCode("\"},{\""));
        assertNull(AuthRoutes.loginCode(null));
    }

    @Test
    void userpageMarkdownIsRenderedAndEscapedServerSide() throws Exception {
        JsonNode body = MAPPER.readTree(
                "{\"player\":{\"info\":{\"userpage_content\":\"**Hello** <script>alert(1)</script>\"}}}");
        DataRoutes.renderUserpage(body);
        String html = body.path("player").path("info").path("userpage_html").asText();
        assertTrue(html.contains("<strong>Hello</strong>"));
        assertTrue(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;"));
        assertFalse(html.contains("<script>"));
    }

    @Test
    void dataRoutesFilterQueryValidatesOptionalServerSideFilters() {
        Map<String, String> mapScores = DataRoutes.filterQuery("get_map_scores",
                Map.of("id", "123", "country", "us", "friends", "1", "lazer", "0"));
        assertEquals("us", mapScores.get("country"));
        assertEquals("1", mapScores.get("friends"));
        assertEquals("0", mapScores.get("lazer"));

        Map<String, String> badMapScores = DataRoutes.filterQuery("get_map_scores",
                Map.of("id", "123", "country", "USA", "friends", "yes", "lazer", "2"));
        assertFalse(badMapScores.containsKey("country"));
        assertFalse(badMapScores.containsKey("friends"));
        assertFalse(badMapScores.containsKey("lazer"));

        Map<String, String> playerScores = DataRoutes.filterQuery("get_player_scores",
                Map.of("id", "5", "lazer", "true"));
        assertEquals("true", playerScores.get("lazer"));
        assertFalse(DataRoutes.filterQuery("get_player_scores", Map.of("id", "5", "lazer", "nope"))
                .containsKey("lazer"));

        Map<String, String> searchPlayers = DataRoutes.filterQuery("search_players",
                Map.of("q", "al", "country", "DE"));
        assertEquals("DE", searchPlayers.get("country"));
        assertFalse(DataRoutes.filterQuery("search_players", Map.of("q", "al", "country", "12"))
                .containsKey("country"));
    }

    @Test
    void lazerAndAvatarValidatorsRejectBadInputs() {
        assertEquals("favourite", LazerRoutes.validFavouriteAction("favourite"));
        assertEquals("unfavourite", LazerRoutes.validFavouriteAction("unfavourite"));
        assertNull(LazerRoutes.validFavouriteAction("delete"));
        assertNull(LazerRoutes.validFavouriteAction(null));

        assertTrue(LazerRoutes.isNumericId("42", 10));
        assertFalse(LazerRoutes.isNumericId("../1", 10));
        assertFalse(LazerRoutes.isNumericId("12345678901", 10));

        assertNull(ImageRoutes.localAvatarFile("../default"));
        assertNull(ImageRoutes.localAvatarFile("abc"));
        assertNull(ImageRoutes.localAvatarFile(""));
    }
}
