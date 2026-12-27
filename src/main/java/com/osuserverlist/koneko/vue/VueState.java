package com.osuserverlist.koneko.vue;

import java.util.LinkedHashMap;
import java.util.Map;

import com.osuserverlist.koneko.App;
import com.osuserverlist.koneko.auth.Auth;
import com.osuserverlist.koneko.auth.UserSession;
import com.osuserverlist.koneko.auth.Verification;
import com.osuserverlist.koneko.config.CaptchaProvider;
import com.osuserverlist.koneko.config.SiteConfig;
import com.osuserverlist.koneko.plugin.PageAccess;
import com.osuserverlist.koneko.plugin.PluginBootstrap;
import com.osuserverlist.koneko.plugin.PluginService;
import com.osuserverlist.koneko.plugin.api.Events;
import com.osuserverlist.koneko.plugin.api.PluginUser;

import io.javalin.http.Context;

/**
 * Builds the object every page needs before it can render anything: the site
 * texts and who is looking at it.
 *
 * <p>It reaches the browser as a plain blocking script from
 * {@code /data/bootstrap.js}, so the data is on the page before Vue starts and
 * no component has to wait for a fetch to render the shell.
 */
public final class VueState {

    private VueState() {
    }

    /** The state of the current request, ready to be serialised to JSON. */
    public static Map<String, Object> of(Context ctx) {
        Map<String, Object> state = new LinkedHashMap<>();

        UserSession session = Auth.current(ctx);

        state.put("site", site(session != null));
        state.put("domain", App.env.getDomain());
        state.put("user", user(session));
        state.put("fastload", fastload());
        state.put("registration", registration());

        // Whether lazer.jar is linked (LAZER_API_URL is set). Pages that explain lazer, such as how to connect,
        // are only shown when there is a lazer server to connect to.
        state.put("lazerEnabled", App.lazer != null);

        // What the plugins contribute to every page: their slots, their
        // navigation entries and their own state keys.
        PluginUser user = session == null ? null : new PluginUser(session.getUserId(),
                session.getUsername(), session.getPrivileges(), null);

        state.put("plugins", PluginBootstrap.state(ctx, user));
        state.put("theme", com.osuserverlist.koneko.theme.ThemeService.getPublicBootstrap());

        // Last, so a plugin may still add or replace a top level key.
        if (PluginService.enabled()) {
            PluginService.events().publish(new Events.Bootstrap(ctx, state, user));
        }

        return state;
    }

    private static Map<String, Object> registration() {
        boolean captcha = App.env.isCaptchaEnabled();
        CaptchaProvider provider = captcha ? App.env.getCaptchaProvider() : CaptchaProvider.NONE;

        Map<String, Object> registration = new LinkedHashMap<>();
        registration.put("enabled", App.site.getServer().isRegistration());
        registration.put("captcha", captcha);
        registration.put("captchaProvider", provider.name());
        registration.put("captchaSiteKey", captcha ? App.env.getCaptchaSiteKey() : "");
        registration.put("captchaField", provider.getField());
        registration.put("captchaScript", provider.getScriptUrl());
        registration.put("captchaGlobal", provider.getGlobalName());

        return registration;
    }

    /** FastLoad settings the browser needs to know about. */
    private static Map<String, Object> fastload() {
        Map<String, Object> fastload = new LinkedHashMap<>();
        fastload.put("enabled", App.env.getFastLoadClientTtlSeconds() > 0);
        fastload.put("clientTtl", App.env.getFastLoadClientTtlSeconds());

        return fastload;
    }

    /** The text of the example config was never meant for players: a server that kept it has no description. */
    static String description(String text) {
        String written = text == null ? "" : text.strip();
        boolean example = written.startsWith("Write the description of your server here")
                || written.startsWith("Set your description in the staff panel");

        return example ? "" : written;
    }

    private static Map<String, Object> site(boolean loggedIn) {
        SiteConfig config = App.site;

        Map<String, Object> site = new LinkedHashMap<>();
        site.put("name", config.getServer().getName());
        site.put("tagline", config.getServer().getTagline());
        site.put("description", description(config.getServer().getDescription()));
        site.put("profileBanner", config.getServer().getProfileBanner());

        Map<String, Object> links = new LinkedHashMap<>();
        links.put("discord", config.getLinks().getDiscord());
        links.put("github", config.getLinks().getGithub());
        links.put("apiDocs", config.getLinks().getApiDocs());
        site.put("links", links);

        Map<String, Object> home = new LinkedHashMap<>();
        home.put("showStats", config.getHome().isShowStats());
        home.put("showLeaderboard", config.getHome().isShowLeaderboard());
        home.put("leaderboardSize", config.getHome().getLeaderboardSize());
        home.put("leaderboardMode", config.getHome().getLeaderboardMode());
        home.put("showNewPlayers", config.getHome().isShowNewPlayers());
        home.put("newPlayersSize", config.getHome().getNewPlayersSize());
        home.put("showTopScores", config.getHome().isShowTopScores());
        home.put("topScoresSize", config.getHome().getTopScoresSize());
        home.put("showBestReplay", config.getHome().isShowBestReplay());
        home.put("showConnectGuide", config.getHome().isShowConnectGuide());
        home.put("heroImage", config.getHome().getHeroImage());
        home.put("logoImage", config.getHome().getLogoImage());
        home.put("logoOnly", config.getHome().isLogoOnly());
        home.put("announcement", config.getHome().getAnnouncement());
        home.put("announcementLink", config.getHome().getAnnouncementLink());
        site.put("home", home);

        // The addresses this visitor gets no links to; the pages themselves are guarded by PageAccess.
        site.put("hiddenPages", PageAccess.hidden(loggedIn));
        site.put("specialModes", config.getFrontend().isSpecialModes());

        return site;
    }

    /** The logged in player, or null. Never the tokens. */
    public static Map<String, Object> user(Context ctx) {
        return user(Auth.current(ctx));
    }

    private static Map<String, Object> user(UserSession session) {

        if (session == null) {
            return null;
        }

        // Re-checked here rather than read from the session, because this runs on every page
        // load: it is what turns the verification page back into an ordinary site the moment
        // the player has logged into the game.
        boolean verified = Verification.verified(session);

        Map<String, Object> user = new LinkedHashMap<>();
        user.put("id", session.getUserId());
        user.put("name", session.getUsername());
        user.put("priv", session.getPrivileges());
        user.put("verified", verified);
        // Read straight off the privileges, so the banner appears on the next
        // page load after a restriction and disappears the same way.
        user.put("restricted", session.isRestricted());

        if (!verified) {
            user.put("verifyPath", Verification.PATH);
            user.put("verifyMessage", Verification.MESSAGE);
        }

        return user;
    }
}
