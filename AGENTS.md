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
- **CSS cascade order:** `koneko.css` was split contiguously (byte-for-byte identical) into `koneko-base.css`, `koneko-pages.css`, `koneko-settings.css`, `koneko-admin.css`, `koneko-features.css`, and `koneko-responsive.css`. Keep that exact `<link>` order in `layout.html` and `preview-diffs.html`. `koneko.css` remains as an `@import` compatibility shim.
- **Spectate scripts:** loaded sequentially in `spectate-view.vue`: `spectate-map.js` → `spectate-skin.js` → `spectate-render.js` → `spectate-player.js` (sharing `window.__konekoSpectate`, exposing `window.KonekoSpectate`).
- **jarsu download:** `/connect` offers one of two files of the latest `OpenBancho/jarsu` release. `LazerRoutes.client` picks it by the `client_mode` lazer.jar reports; the file names must match jarsu's `release.ps1`.
- **Plugins & Themes:**
  - `plugin/PluginService.java` loads PF4J `.jar` plugins from `PLUGINS_DIR` (shared with bancho.jar and lazer.jar) before `Javalin.create(...)`. `PluginFolder` exists in all three servers; keep the copies the same.
  - `marketplace/` installs signed plugins and themes from `MARKETPLACE_URL` (`/admin/marketplace`, developers with 2FA only). Only koneko-web writes `state.json`.
  - `theme/InstalledThemes.java` is the folder `.config/themes/` (`<id>.json` plus one picture); `ThemeService.java` applies one of them (`/admin/themes`), `ThemeSecurity.java` checks its CSS and script. Nothing fetches a theme from a URL except the marketplace.
  - Marketplace pictures go through `/admin/api/marketplace/image/{name}`: the address of a closed plugin's picture contains the server's access key and must never reach a page.
