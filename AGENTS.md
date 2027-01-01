# koneko-web — Agent Guide

Java 25 + Gradle 9.0 + Javalin 7.2 web frontend for OpenBancho. No npm/Node build — `.vue` templates are assembled server-side by `KonekoVue` and rendered with Vue 3 in the browser.

## Build, Test & Run (Windows PowerShell)
```powershell
.\gradlew.bat test shadowJar pluginApiJar
java -Xms256m -Xmx512m -jar build\libs\koneko-web-shaded.jar
```
- `shadowJar` depends on `test`; unit tests must stay **100% offline** (no DNS/network/DB).
- Local default port: `http://localhost:8305` (configured via `.env` and `.config/config.yml`).

## Strict JitPack Plugin API Freeze
`pluginApiJar` publishes `com.github.openbancho:koneko-web` for PF4J plugin authors (`compileOnly`). **DO NOT move, rename, or break public signatures in:**
- `com.osuserverlist.koneko.plugin.api.**`
- `com.osuserverlist.koneko.config.Env*`
- `com.osuserverlist.koneko.config.SiteConfig*`
- `com.osuserverlist.koneko.api.ApiException`

## Key Conventions
- **Component scoping (`KonekoVue`):**
  - `src/main/resources/vue/components/*.vue` (non-admin) → shared across every page.
  - `src/main/resources/vue/views/<view>.vue` → loaded only for that route.
  - `src/main/resources/vue/views/<view>/*.vue` → view-scoped subcomponents loaded **only** for `<view>` (e.g. `views/settings-view/settings-crop-dialog.vue`, `settings-2fa-card.vue`).
  - Inside `.vue` `<script>` blocks, never write a literal closing script tag; escape as `\u003c/script>`.
- **Flat `/css/` & `/js/` asset cache-busting:** `KonekoVue.ASSET_REFERENCE` hashes `/(css|js)/[A-Za-z0-9._-]+\.(css|js)?v=...` automatically, so keep stylesheets and scripts flat under `public/css/` and `public/js/`.
- **Stylesheets:** one file per subject in `public/css/`, linked in `layout.html` in the order of the cascade; `koneko.css` only imports them all in the same order, for pages outside of the layout. `KonekoStructureTest` checks the order and the rules below.
  - Shared: `tokens` (colours, distances, text sizes, corners), `base` (the document), `layout` (page frame, header, footer, distances between the parts of a page), `controls` (buttons, fields, filters, modes), `components` (cards, tables, lists, badges, dialogs), `nav`. Pages: `home`, `rankings`, `profile` (also friends and clans), `beatmaps`, `scores`, `content`, `account`, `spectate`, `staff`, `daily`. `theme` is what the layout of a theme changes, and `touch` is last.
  - A selector lives in one file. If two pages need it, it belongs in `controls` or `components`.
  - Distances are `--space-1` to `--space-10`, text sizes `--size-1` to `--size-9`. Three have a name: `--gutter` (edge of the page to its content), `--gap-section` (between cards), `--pad-card` (inside a card).
  - **The parts of a page have no outer margins.** `.page > *` gets `--gap-section` below it and the footer keeps its own room, so a new page is only `<site-nav>`, `<page-head>`, its cards and `<site-footer>`. Header strips that run over the full width are listed once in `layout.css`. Columns and rows of cards use `gap: var(--gap-section)`.
  - Cards that stand next to each other are as tall as the tallest one (`.home-grid`), never two independent columns. A card with something beside its heading uses `.card-head`, with `.card-more` for the link.
- **Section colours:** `site-nav.vue` writes the section of the page to `<html data-section>`, and `tokens.css` derives every surface and the accent from that section's `--hue` and `--vivid`. Use the variables, never fixed colours: a theme sets the same variables and replaces all of it. The old names (`--bg`, `--bg-card`, `--border`, ...) stay as aliases, because themes and plugins use them.
- **Page frame:** a page is `.page` with `<site-nav>`, `<page-head>` (title, icon, tabs) and `<site-footer>`. Shared pieces: `load-state`, `mode-picker`, `page-pager`, `switch-row`, `country-flag`, `clan-tag`, `mode-icon`, `grade-badge`, `mod-list`, `rank-podium`.
  - A dropdown is `<select-box>` around a normal `<select>`, which keeps the value and the `v-model`. Questions and short notes go through `site-dialogs.vue`, never through `confirm()` or `alert()`. `site-search.vue` is the search behind Ctrl+K and the field in the navigation.
- **Staff panel:** `admin-panel-view.vue` shows the core sections without a page load. A new one needs `views/admin-<name>-view.vue`, a route in `ViewRoutes`, its name in `owns()` of `admin-panel-view.vue`, and an entry in `admin-shell.vue`. Every other `/admin/...` address belongs to a plugin and is loaded as a page.
  - A row of `/admin/players` only informs and links; everything staff can do is on `/admin/players/{id}` (`admin-player-view.vue`). The old `/admin/moderation` addresses redirect there; bancho.jar still calls the section `moderation` in `/admin/access`.
  - `admin-log-list.vue` is the log, on `/admin/logs` and, with `:user-id`, on a player's page. Filters and page are in the address.
- **Settings:** `/admin/site` (Customize: names, pictures, texts) and `/admin/settings` (what the website and the servers do) both save, each only its own keys, through `SiteSettingsRoutes`. The website's part goes to `.config/settings.json` (`SiteSettings`), which wins over `config.yml` and `REGISTRATION_ENABLED`; the servers' part goes to bancho.jar. The mail server (tab Emails) is its own request, `/admin/api/mail`, and only for developers. The `plugins` section stays in `config.yml` only. `/admin/performance` (pp system, recalculation) only talks to bancho.jar.
  - **Who sees which page** (`frontend.pages`): `plugin/PageAccess` has the list of pages that can be limited, refuses the visit, and tells the browser which links to leave out (`linkHidden(href)` in `layout.html`). A new public page belongs in its list; a new link to one asks `linkHidden`.
  - **`frontend.local_files`**: `CdnRoutes` serves the files `layout.html` takes from CDNs, cached in `data/cdn-cache`. A new CDN file belongs in its patterns; `CdnRoutesTest` fails otherwise. Stylesheets in `/css` load nothing from outside.
- **Backups:** `/admin/backups` (developers only) talks to `backup-files.sh` of bjar-docker through files in `data/backup`, see `BackupRoutes`. Passwords only go there, never back.
- **Content:** news, changelog, wiki, packs, comments and the daily challenge live in lazer.jar. `ContentRoutes` reads and writes them with `LAZER_API_KEY`; without lazer.jar those pages are hidden. The texts are stored as Markdown, because the game reads them too. `rich-editor.vue` shows them formatted (`/admin/api/content/preview`) and writes Markdown back; whatever `docs/Markdown.java` learns, `toMarkdown()` there must learn as well, or an edit loses it.
- **Spectate scripts:** loaded sequentially in `spectate-view.vue`: `spectate-map.js` → `spectate-skin.js` → `spectate-render.js` → `spectate-player.js` (sharing `window.__konekoSpectate`, exposing `window.KonekoSpectate`).
- **jarsu download:** `/connect` offers one of two files of the latest `OpenBancho/jarsu` release. `LazerRoutes.client` picks it by the `client_mode` lazer.jar reports; the file names must match jarsu's `release.ps1`.
- **Plugins & Themes:**
  - `plugin/PluginService.java` loads PF4J `.jar` plugins from `PLUGINS_DIR` (shared with bancho.jar and lazer.jar) before `Javalin.create(...)`. `PluginFolder` exists in all three servers; keep the copies the same.
  - `marketplace/` installs signed plugins and themes from `MARKETPLACE_URL` (`/admin/marketplace`, developers only, and with 2FA unless `STAFF_2FA_REQUIRED=false`). Only koneko-web writes `state.json`.
  - `theme/InstalledThemes.java` is the folder `.config/themes/` (`<id>.json` plus one picture); `ThemeService.java` applies one of them (`/admin/themes`), `ThemeSecurity.java` checks its CSS and script. Nothing fetches a theme from a URL except the marketplace.
  - **Layout of a theme:** besides colours a theme has `layout` (`{"nav": "side", "cards": "glass", ...}`) and `pages` (order and hidden blocks of the front page and the profile). `ThemeLayout.java` lists every choice; the server writes them as `data-<option>` on `<html>`, so a page never jumps, and `theme.css` holds what each of them does. The first choice of an option is the default and is never written down. A new choice needs its entry in `ThemeLayout` and its rules in `theme.css`; `ThemeLayoutTest` fails if one does nothing. The CSS of a theme is left out of pages with a password (`ThemeService.stylesheetAllowed`, same list in `theme-runtime.vue`).
  - **Own themes** (`own-...`) are made in the closed plugin `theme-editor` of the marketplace, through `PluginContext.themes()` (`PluginThemes`). The website itself only applies and deletes them, and shows them without the plugin too. `/admin/themes` has the slots `admin.themes` (top of the page) and `admin.theme` (each theme, context `theme`) for it.
  - **Pages of plugins for staff:** a plugin component whose name starts with `admin-` is only sent to staff, and a page that shows one asks for the same login and 2FA as the staff panel.
  - Marketplace pictures go through `/admin/api/marketplace/image/{name}`: the address of a closed plugin's picture contains the server's access key and must never reach a page.
