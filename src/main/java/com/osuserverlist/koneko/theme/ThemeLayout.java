package com.osuserverlist.koneko.theme;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a theme can change about the layout: one choice per option, and for some pages which parts they have in which order.
 *
 * <p>This is the only list of them. The theme editor in the staff panel is built from {@link #definitions()}, the chosen values
 * are written to {@code <html data-nav="side" ...>}, and {@code theme.css} and the components do the rest. Nothing here is free
 * text, which is why the layout also applies to the pages with a password field, where a theme's stylesheet does not.</p>
 *
 * <p>An option or a choice this version does not know is left out instead of refused, so a theme made for a newer version
 * still works. The first choice is the default and is not written down.</p>
 */
public final class ThemeLayout {

    public record Choice(String id, String label) {
    }

    public record Option(String id, String group, String label, List<Choice> choices) {
    }

    public record Page(String id, String label, List<Choice> blocks) {
    }

    public static final List<Option> OPTIONS = List.of(
            option("nav", "Frame", "Navigation", "bar", "Bar on top", "float", "Floating bar", "center", "Logo in the middle",
                    "side", "Column on the left"),
            option("frame", "Frame", "Page", "sheet", "One sheet", "cards", "Loose cards", "full", "Edge to edge"),
            option("head", "Frame", "Page heading", "strip", "Strip with icon", "banner", "Large banner", "plain", "Only the title"),
            option("width", "Frame", "Width", "normal", "Normal", "narrow", "Narrow", "wide", "Wide", "full", "Whole window"),
            option("backdrop", "Frame", "Background", "triangles", "Triangles", "glow", "Soft glow", "grid", "Grid", "dots", "Dots",
                    "plain", "Plain"),
            option("footer", "Frame", "Footer", "columns", "Columns", "center", "Centred", "slim", "One line"),

            option("cards", "Style", "Cards", "filled", "Filled", "outline", "Outlined", "glass", "Glass", "flat", "No box"),
            option("corners", "Style", "Corners", "normal", "Normal", "sharp", "Sharp", "round", "Round"),
            option("density", "Style", "Spacing", "normal", "Normal", "compact", "Compact", "roomy", "Roomy"),
            option("buttons", "Style", "Buttons", "solid", "Solid", "pill", "Pill", "soft", "Soft", "outline", "Outlined"),
            option("tabs", "Style", "Tabs", "line", "Underlined", "pill", "Pills", "block", "Blocks"),
            option("font", "Style", "Font", "torus", "Torus", "rounded", "Rounded", "system", "System", "serif", "Serif",
                    "mono", "Typewriter"),

            option("hero", "Pages", "Top of the front page", "split", "Text and figures", "center", "Centred", "compact", "Small"),
            option("news", "Pages", "News", "lead", "One large", "grid", "All the same"),
            option("podium", "Pages", "First three of a ranking", "stage", "Podium", "none", "In the table"),
            option("tables", "Pages", "Rankings", "rows", "Separate rows", "lines", "Lines", "stripes", "Stripes"),
            option("beatmaps", "Pages", "Beatmaps", "cards", "Cards", "tiles", "Large covers", "list", "List"),
            option("profile", "Pages", "Profile", "classic", "Full width", "side", "Player on the left"));

    public static final List<Page> PAGES = List.of(
            new Page("home", "Front page", choices("hero", "Welcome", "news", "News", "replay", "Best play", "players", "Top players",
                    "daily", "Daily challenge", "scores", "Best scores", "countries", "Top countries", "clans", "Top clans",
                    "new-players", "New players", "about", "About the server")),
            new Page("profile", "Profile", choices("me", "About me", "activity", "Recent activity", "pinned", "Pinned scores",
                    "ranks", "Best scores", "firsts", "First places", "medals", "Medals", "playcount", "Playcount graph",
                    "most-played", "Most played", "recent", "Last scores", "beatmaps", "Submitted beatmaps")));

    private ThemeLayout() {
    }

    private static Option option(String id, String group, String label, String... choices) {
        return new Option(id, group, label, choices(choices));
    }

    private static List<Choice> choices(String... texts) {
        List<Choice> choices = new ArrayList<>();
        for (int i = 0; i < texts.length; i += 2) {
            choices.add(new Choice(texts[i], texts[i + 1]));
        }
        return List.copyOf(choices);
    }

    /** What the theme editor offers. */
    public static Map<String, Object> definitions() {
        return Map.of("options", OPTIONS, "pages", PAGES);
    }

    /** @return the known choices in {@code raw} that differ from the default */
    public static Map<String, String> layout(Object raw) {
        Map<String, String> layout = new LinkedHashMap<>();
        if (raw instanceof Map<?, ?> sent) {
            for (Option option : OPTIONS) {
                String value = String.valueOf(sent.get(option.id()));
                if (option.choices().stream().skip(1).anyMatch(choice -> choice.id().equals(value))) {
                    layout.put(option.id(), value);
                }
            }
        }
        return layout;
    }

    /**
     * Every part of every page a theme arranges, in its order. Parts it does not name come last, so one that is new in a later
     * version is not lost, and the ones it hides are in a list of their own.
     */
    public static Map<String, Object> pages(Object raw) {
        Map<String, Object> pages = new LinkedHashMap<>();
        if (raw instanceof Map<?, ?> sent) {
            for (Page page : PAGES) {
                if (sent.get(page.id()) instanceof Map<?, ?> wanted) {
                    List<String> known = page.blocks().stream().map(Choice::id).toList();
                    Set<String> order = known(wanted.get("order"), known);
                    order.addAll(known);
                    Set<String> hidden = known(wanted.get("hidden"), known);
                    if (!hidden.isEmpty() || !List.copyOf(order).equals(known)) {
                        pages.put(page.id(), Map.of("order", List.copyOf(order), "hidden", List.copyOf(hidden)));
                    }
                }
            }
        }
        return pages;
    }

    private static Set<String> known(Object raw, List<String> known) {
        Set<String> blocks = new LinkedHashSet<>();
        if (raw instanceof List<?> list) {
            list.stream().map(String::valueOf).filter(known::contains).forEach(blocks::add);
        }
        return blocks;
    }

    /** The attributes of {@code <html>} for a checked layout. */
    static String attributes(Object layout) {
        StringBuilder attributes = new StringBuilder();
        layout(layout).forEach((option, value) -> attributes.append(" data-").append(option).append("=\"").append(value).append('"'));
        return attributes.toString();
    }
}
