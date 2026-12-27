package com.osuserverlist.koneko.routes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

class Wave2RoutesTest {

    @Test
    void forgotPasswordEmailValidationAcceptsOnlyValidAddresses() {
        assertEquals("player@example.com", AuthRoutes.normalizeEmail("  player@example.com "));
        assertNull(AuthRoutes.normalizeEmail(null));
        assertNull(AuthRoutes.normalizeEmail(""));
        assertNull(AuthRoutes.normalizeEmail("not-an-email"));
        assertNull(AuthRoutes.normalizeEmail("bad @example.com"));
        assertNull(AuthRoutes.normalizeEmail("a@localhost"));
        assertNull(AuthRoutes.normalizeEmail("a".repeat(250) + "@example.com"));
    }

    @Test
    void accountRequestRankMapIdValidationRequiresPositiveInteger() {
        assertTrue(AccountRoutes.hasPositiveIntField("{\"map_id\":12345}", "map_id"));
        assertFalse(AccountRoutes.hasPositiveIntField("{\"map_id\":0}", "map_id"));
        assertFalse(AccountRoutes.hasPositiveIntField("{\"map_id\":-5}", "map_id"));
        assertFalse(AccountRoutes.hasPositiveIntField("{\"map_id\":\"123\"}", "map_id"));
        assertFalse(AccountRoutes.hasPositiveIntField("{\"map_id\":1.5}", "map_id"));
        assertFalse(AccountRoutes.hasPositiveIntField("{}", "map_id"));
        assertFalse(AccountRoutes.hasPositiveIntField("not json", "map_id"));
    }

    @Test
    void adminNumericIdValidationRejectsTraversalAndOverflow() {
        assertTrue(AdminRoutes.isNumericId("42", 10));
        assertFalse(AdminRoutes.isNumericId("", 10));
        assertFalse(AdminRoutes.isNumericId("../1", 10));
        assertFalse(AdminRoutes.isNumericId("42abc", 10));
        assertFalse(AdminRoutes.isNumericId("12345678901", 10));
    }

    @Test
    void adminAppealsSectionIsWiredEndToEnd() throws Exception {
        String view = Files.readString(Path.of("src/main/resources/vue/views/admin-appeals-view.vue"));
        assertTrue(view.contains("id=\"admin-appeals-view\""));
        assertTrue(view.contains("app.component(\"admin-appeals-view\""));
        assertTrue(view.contains("/admin/api/appeals"));
        assertTrue(view.contains("/admin/api/appeals/resolve"));

        String panel = Files.readString(Path.of("src/main/resources/vue/views/admin-panel-view.vue"));
        assertTrue(panel.contains("\"appeals\""));

        String shell = Files.readString(Path.of("src/main/resources/vue/components/admin-shell.vue"));
        assertTrue(shell.contains("/admin/appeals"));

        String routes = Files.readString(Path.of("src/main/java/com/osuserverlist/koneko/routes/ViewRoutes.java"));
        assertTrue(routes.contains("\"/admin/appeals\""));
    }
}
