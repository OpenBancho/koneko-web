package com.osuserverlist.koneko.plugin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class PageAccessTest {

    private static final List<PageAccess.Page> PAGES = List.of(new PageAccess.Page("/u", ""), new PageAccess.Page("/beatmaps", ""),
            new PageAccess.Page("/shop", ""), new PageAccess.Page("/shop/news", ""));

    private static String audience(String address) {
        return PageAccess.audience(PAGES, Map.of("/u", "members", "/beatmaps", "nobody", "/shop", "members_link", "/login", "nobody"), address);
    }

    @Test
    void aRuleCoversThePageAndEverythingBelowIt() {
        assertEquals("members", audience("/u/3"));
        assertEquals("members", audience("/scores/12"));
        assertEquals("nobody", audience("/beatmapsets/4"));
        assertEquals("members_link", audience("/shop/hats"));
        // A page of its own does not follow the one above it.
        assertNull(audience("/shop/news"));
        assertNull(audience("/users"));
        // Only listed pages can be limited, so nobody is locked out of the login.
        assertNull(audience("/login"));
    }
}
