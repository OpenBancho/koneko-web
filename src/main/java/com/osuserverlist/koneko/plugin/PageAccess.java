package com.osuserverlist.koneko.plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.osuserverlist.koneko.App;
import com.osuserverlist.koneko.auth.Auth;

import io.javalin.http.Context;
import io.javalin.http.NotFoundResponse;

/** Who sees which page, as chosen in the staff panel under Settings. Only the pages listed here can be limited. */
public final class PageAccess {

    /** The page is open, but only players who are logged in get a link to it. */
    static final String MEMBERS_LINK = "members_link";
    static final String MEMBERS = "members";
    static final String NOBODY = "nobody";

    /** @param path the start of its address */
    public record Page(String path, String label) {
    }

    private static final List<Page> CORE = List.of(
            new Page("/leaderboard", "Rankings"),
            new Page("/beatmaps", "Beatmaps"),
            new Page("/tournaments", "Tournaments and map pools"),
            new Page("/matches", "Multiplayer matches"),
            new Page("/players", "All players"),
            new Page("/u", "Player profiles and scores"),
            new Page("/spectate", "Watching live games"),
            new Page("/connect", "How to connect"));

    private static final List<Page> LAZER = List.of(
            new Page("/packs", "Beatmap packs"),
            new Page("/news", "News"),
            new Page("/wiki", "Wiki"),
            new Page("/changelog", "Changelog"));

    /** Other addresses of the same content. */
    private static final Map<String, String> SAME_AS = Map.of(
            "/beatmapsets", "/beatmaps", "/clans", "/leaderboard", "/groups", "/players", "/scores", "/u");

    private PageAccess() {
    }

    public static List<Page> pages() {
        List<Page> pages = new ArrayList<>(CORE);
        if (App.lazer != null) {
            pages.addAll(LAZER);
        }
        if (PluginService.enabled()) {
            for (Contributions.Page entry : PluginService.contributions().pages) {
                String path = entry.page().path();
                if (!entry.page().requiresLogin() && !PluginRoutes.LEGAL_PAGES.contains(path) && !path.startsWith("/admin") && !path.contains("{") && !path.contains("<")) {
                    pages.add(new Page(path, entry.page().title().isBlank() ? path : entry.page().title()));
                }
            }
        }
        return pages;
    }

    /** @return true when the visitor may not see this page and has been sent away */
    public static boolean blocks(Context ctx) {
        String audience = audience(pages(), App.site.getFrontend().getPages(), ctx.path());
        if (NOBODY.equals(audience)) {
            throw new NotFoundResponse();
        }
        if (MEMBERS.equals(audience) && Auth.current(ctx) == null) {
            ctx.redirect("/login");
            return true;
        }
        return false;
    }

    /** The starts of the addresses this visitor gets no links to. */
    public static List<String> hidden(boolean loggedIn) {
        Map<String, String> rules = App.site.getFrontend().getPages();
        return pages().stream().map(Page::path).filter(path -> {
            String audience = rules.get(path);
            return NOBODY.equals(audience) || !loggedIn && (MEMBERS.equals(audience) || MEMBERS_LINK.equals(audience));
        }).toList();
    }

    /** @return null when nothing limits this address */
    static String audience(List<Page> pages, Map<String, String> rules, String address) {
        String path = address;
        for (Map.Entry<String, String> alias : SAME_AS.entrySet()) {
            if (covers(alias.getKey(), address)) {
                path = alias.getValue();
            }
        }

        String best = "";
        for (Page page : pages) {
            if (covers(page.path(), path) && page.path().length() > best.length()) {
                best = page.path();
            }
        }
        return rules.get(best);
    }

    private static boolean covers(String page, String path) {
        return path.equals(page) || path.startsWith(page + "/");
    }
}
