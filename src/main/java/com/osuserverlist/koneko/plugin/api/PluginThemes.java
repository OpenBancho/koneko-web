package com.osuserverlist.koneko.plugin.api;

import java.io.IOException;
import java.util.Map;

/**
 * The themes of the site, for a plugin that makes them.
 *
 * <p>The site checks everything it saves, so a theme can never hold more than one from the marketplace. Who may make themes is
 * the plugin's question to answer.
 */
public interface PluginThemes {

    /** What a theme can lay out: {@code options} with their choices, and {@code pages} with their blocks. */
    Map<String, Object> options();

    /** One installed theme, or null. */
    Map<String, Object> get(String id) throws IOException;

    /**
     * Saves a theme made on this server. One in use changes on the site right away.
     *
     * @param theme      an {@code id} of an own theme changes that one, everything else becomes a new theme
     * @param stylesheet whether this person may write CSS; without it, the theme keeps the CSS it had
     * @param staffName  who made it, for the log and as its author
     * @return the id of the theme
     * @throws IllegalArgumentException with a message for that person when the theme cannot be saved
     */
    String save(Map<String, Object> theme, boolean stylesheet, String staffName) throws IOException;
}
