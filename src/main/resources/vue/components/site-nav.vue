<template id="site-nav">
    <!-- The restriction strip belongs above everything, so it is part of the
         bar every page already renders rather than something each page has to
         remember to include. It renders nothing at all unless the account
         looking at the page is restricted. -->
    <header class="nav">
        <div class="nav-inner">
            <a class="nav-brand" href="/">
                <span class="nav-logo" :class="{ 'is-wide': logoOnly }">
                    <img v-if="logo" :src="logo" :alt="site.name">
                    <span v-else>{{ initials }}</span>
                </span>

                <span class="nav-brand-text" v-if="!logoOnly">
                    <span class="nav-name">{{ site.name }}</span>
                    <span class="nav-tagline" v-if="site.tagline">{{ site.tagline }}</span>
                </span>
            </a>

            <!-- On a phone the links and the search sit in a panel behind this button; on a wide screen the panel is
                 the bar itself and the button is not there. -->
            <button class="nav-toggle" type="button" :aria-expanded="panelOpen ? 'true' : 'false'"
                aria-controls="nav-extra" aria-label="Menu" @click="panelOpen = !panelOpen">
                <i :class="panelOpen ? 'fas fa-times' : 'fas fa-bars'" aria-hidden="true"></i>
            </button>

            <div class="nav-extra" id="nav-extra" :class="{ 'is-open': panelOpen }">
                <!-- One list, built from the core sections and the entries plugins added, sorted by order. A plugin can
                     hide any entry by id, inside a section as well, so a core link can be replaced rather than doubled. -->
                <nav class="nav-links" aria-label="Main">
                    <div class="nav-group" v-for="item in navLinks" :key="item.id"
                        :class="{ 'is-open': openGroup === item.id }"
                        @mouseenter="hover(item.id)" @mouseleave="hover('')" @focusin="focusGroup(item.id)">
                        <a :href="item.href" :target="item.external ? '_blank' : null"
                            :rel="item.external ? 'noopener' : null" :class="{ 'is-current': isCurrent(item) }"
                            :aria-haspopup="item.items ? 'true' : null"
                            :aria-expanded="item.items ? (openGroup === item.id ? 'true' : 'false') : null"
                            @click="onGroupClick($event, item)">{{ item.label }}<i
                            class="fas fa-chevron-down nav-group-caret" v-if="item.items" aria-hidden="true"></i></a>

                        <div class="nav-group-menu" v-if="item.items">
                            <a v-for="entry in item.items" :key="entry.id" :href="entry.href"
                                :target="entry.external ? '_blank' : null" :rel="entry.external ? 'noopener' : null"
                                @click="closeAll">{{ entry.label }}</a>
                        </div>
                    </div>

                    <koneko-slot name="nav.links"></koneko-slot>
                </nav>

                <!-- A player search in the bar itself: looking someone up is the thing people come here to do most
                     often, and it should not need a page of its own to start. -->
                <form class="nav-search" role="search" v-if="!linkHidden('/players')" @submit.prevent="searchPlayers">
                    <input class="nav-search-input" type="search" v-model="query" @input="suggest"
                        placeholder="Find a player" aria-label="Find a player" autocomplete="off">

                    <div class="nav-search-results" v-if="found.length">
                        <a v-for="player in found" :key="player.id" :href="'/u/' + player.id" @click="closeAll">
                            <img :src="avatarOf(player.id)" alt="" width="24" height="24">
                            <span>{{ player.name }}</span>
                            <country-flag :code="player.country"></country-flag>
                        </a>
                    </div>
                </form>
            </div>

            <div class="nav-actions">
                <!-- Everything that belongs to the person rather than to the site
                     sits behind one control: the profile, the settings, the staff
                     panel and the way out. They were four separate items competing
                     for room with the section links, which is what pushed the bar
                     into two lines. -->
                <div class="nav-menu" v-if="user && $koneko.lazerEnabled">
                    <button class="nav-menu-trigger nav-bell" type="button" aria-label="Notifications"
                        :aria-expanded="notifOpen ? 'true' : 'false'" @click="toggleNotifications">
                        <i class="fas fa-bell" aria-hidden="true"></i>
                        <span class="badge" v-if="unreadCount > 0">{{ unreadCount > 99 ? '99+' : unreadCount }}</span>
                    </button>

                    <div class="nav-menu-panel" v-if="notifOpen">
                        <div class="nav-menu-item" v-if="!notifications.length">
                            <span class="muted small">No notifications</span>
                        </div>
                        <div class="nav-menu-item" v-for="(item, idx) in notifications" :key="item.id || idx">
                            <span class="small">{{ item.name || item.title || item.message || "Notification" }}</span>
                        </div>
                        <template v-if="unreadCount > 0">
                            <span class="nav-menu-line"></span>
                            <button class="nav-menu-item" type="button" @click="markNotificationsRead">
                                Mark all read
                            </button>
                        </template>
                    </div>
                </div>

                <div class="nav-menu" v-if="user">
                    <button class="nav-menu-trigger" :class="menuOpen ? 'is-open' : ''"
                        type="button" aria-haspopup="true"
                        :aria-expanded="menuOpen ? 'true' : 'false'"
                        @click="menuOpen = !menuOpen">
                        <img class="nav-user-avatar" :src="avatar" :alt="user.name">
                        <span class="nav-menu-name">{{ user.name }}</span>
                        <i class="fas fa-chevron-down nav-menu-caret" aria-hidden="true"></i>
                    </button>

                    <div class="nav-menu-panel" v-if="menuOpen">
                        <a class="nav-menu-item" :href="'/u/' + user.id">Profile</a>
                        <a class="nav-menu-item" href="/clan">My clan</a>
                        <a class="nav-menu-item" href="/followers">Followers</a>
                        <a class="nav-menu-item" href="/settings">Settings</a>

                        <!-- Staff only, and set apart: it leaves the site proper for
                             the panel, which is a different kind of place. -->
                        <template v-if="isStaff">
                            <span class="nav-menu-line"></span>
                            <a class="nav-menu-item" href="/admin">Staff panel</a>
                        </template>

                        <span class="nav-menu-line"></span>

                        <button class="nav-menu-item is-danger" type="button"
                            @click="logout">Log out</button>
                    </div>
                </div>

                <template v-else>
                    <!-- The way in for somebody who has no account yet sits next
                         to the way in for somebody who has one, and disappears
                         with REGISTRATION_ENABLED. -->
                    <!-- button-ghost, not button-quiet: the latter only drops the
                         background, and .button carries no border, so the label
                         was left standing on nothing. -->
                    <a class="button button-small button-ghost" v-if="registration.enabled"
                        href="/register">Sign up</a>

                    <a class="button button-small" href="/login">Log in</a>
                </template>

                <koneko-slot name="nav.actions"></koneko-slot>
            </div>
        </div>

        <restriction-banner></restriction-banner>
    </header>
</template>

<script>
    app.component("site-nav", {
        template: "#site-nav",
        data: () => ({
            query: "",
            found: [],
            menuOpen: false,
            notifOpen: false,
            notifications: [],
            unreadCount: 0,
            panelOpen: false,
            openGroup: ""
        }),
        computed: {
            site() {
                return this.$koneko.site || {};
            },
            links() {
                return this.site.links || {};
            },
            home() {
                return this.site.home || {};
            },
            logo() {
                return this.home.logoImage || "";
            },
            // A wide logo that already holds the name stands alone.
            logoOnly() {
                return !!(this.logo && this.home.logoOnly);
            },
            // Without a logo the mark falls back to the initials of the
            // server name, so the bar never has an empty hole in it.
            initials() {
                const name = String(this.site.name || "").trim();

                if (!name) return "?";

                return name.split(/\s+/).slice(0, 2)
                    .map(word => word.charAt(0).toUpperCase()).join("");
            },
            user() {
                return this.$koneko.user;
            },
            registration() {
                return this.$koneko.registration || { enabled: false };
            },
            // The links the site itself owns. Every one has an id, which is what registry.hideNavItem(id) refers to;
            // the ids from before there were sections ("connect", "community", "api") still name the same links.
            coreLinks() {
                const lazer = this.$koneko.lazerEnabled;

                return [
                    { id: "leaderboard", label: "Rankings", href: "/leaderboard", order: 10, items: [
                        { id: "leaderboard.players", label: "Players", href: "/leaderboard" },
                        { id: "leaderboard.countries", label: "Countries", href: "/leaderboard/countries" },
                        { id: "leaderboard.clans", label: "Clans", href: "/leaderboard/clans" },
                        { id: "leaderboard.top-plays", label: "Top plays", href: "/leaderboard/top-plays" },
                        { id: "leaderboard.daily", label: "Daily challenge", href: lazer && "/leaderboard/daily" }
                    ] },
                    { id: "beatmaps", label: "Beatmaps", href: "/beatmaps", order: 20, items: [
                        { id: "beatmaps.listing", label: "Beatmap listing", href: "/beatmaps" },
                        { id: "beatmaps.packs", label: "Beatmap packs", href: lazer && "/packs" },
                        { id: "beatmaps.pools", label: "Tournaments", href: "/tournaments" }
                    ] },
                    { id: "social", label: "Community", href: "/players", order: 30, items: [
                        { id: "social.players", label: "All players", href: "/players" },
                        { id: "social.matches", label: "Matches", href: "/matches" },
                        { id: "social.news", label: "News", href: lazer && "/news" },
                        { id: "community", label: "Discord", href: this.links.discord, external: true }
                    ] },
                    { id: "help", label: "Help", href: "/connect", order: 40, items: [
                        { id: "connect", label: "How to connect", href: "/connect" },
                        { id: "help.wiki", label: "Wiki", href: lazer && "/wiki" },
                        { id: "help.changelog", label: "Changelog", href: lazer && "/changelog" },
                        { id: "help.restrictions", label: "Account restrictions", href: "/restrictions" },
                        { id: "api", label: "API", href: this.links.apiDocs, external: true }
                    ] }
                ];
            },
            // The same four bits the server checks. This decides whether the
            // staff entry appears in the account menu, never whether a request
            // is allowed: every panel endpoint checks the privileges again.
            isStaff() {
                const user = this.$koneko.user;

                if (!user) return false;

                const staffMask = (1 << 10) | (1 << 11) | (1 << 12) | (1 << 13) | (1 << 14);

                return ((user.priv || 0) & staffMask) !== 0;
            },
            // Plugin entries are already filtered by the server: one that needs
            // privileges is never sent to a browser that may not see it.
            navLinks() {
                return this.mergeNav(this.coreLinks, this.pluginNav("nav"));
            },
            avatar() {
                return this.avatarOf(this.user.id);
            }
        },
        methods: {
            // Core entries and plugin entries, minus everything hidden, in order. Entries without a href (an unset
            // Discord link, a page that needs a lazer server) drop out on their own, and so does an empty section.
            mergeNav(core, contributed) {
                const hidden = this.pluginNavHidden();
                const shown = item => item.href && hidden.indexOf(item.id) === -1 && !this.linkHidden(item.href);

                return core.map(section => {
                    const items = section.items.filter(shown);

                    // A section always leads somewhere it still has; one with a single page needs no menu.
                    return Object.assign({}, section, {
                        href: items.length ? items[0].href : "", external: items.length ? items[0].external : false,
                        items: items.length > 1 ? items : null
                    });
                }).concat(contributed)
                    .filter(shown)
                    .sort((left, right) => (left.order || 0) - (right.order || 0));
            },
            sectionPages() {
                return {
                    leaderboard: /^\/(leaderboard|clans?)(\/|$)/, beatmaps: /^\/(beatmaps|beatmapsets|packs|tournaments|scores)(\/|$)/,
                    social: /^\/(players|matches|news|groups|u|spectate|followers)(\/|$)/, help: /^\/(connect|wiki|changelog|restrictions)(\/|$)/,
                    staff: /^\/admin(\/|$)/
                };
            },
            isCurrent(item) {
                const path = window.location.pathname;
                const pages = this.sectionPages();

                return pages[item.id] ? pages[item.id].test(path) : !item.external && path === item.href;
            },
            /** Every section has a colour of its own, see tokens.css. */
            markSection() {
                const pages = this.sectionPages();

                document.documentElement.dataset.section =
                    Object.keys(pages).find(id => pages[id].test(window.location.pathname)) || "home";
            },
            canHover() {
                return window.matchMedia("(hover: hover) and (min-width: 1024px)").matches;
            },
            hover(id) {
                if (this.canHover()) this.openGroup = id;
            },
            focusGroup(id) {
                // A finger focuses the link too; the click below decides there.
                if (this.canHover()) this.openGroup = id;
            },
            // On a wide touch screen the first tap opens the menu and the second one follows the link.
            onGroupClick(event, item) {
                const wide = window.matchMedia("(min-width: 1024px)").matches;

                if (item.items && wide && !this.canHover() && this.openGroup !== item.id) {
                    event.preventDefault();
                    this.openGroup = item.id;
                    return;
                }

                this.closeAll();
            },
            closeAll() {
                this.menuOpen = false;
                this.notifOpen = false;
                this.panelOpen = false;
                this.openGroup = "";
                this.found = [];
            },
            async loadNotifications() {
                if (!this.user || !this.$koneko.lazerEnabled) return;
                try {
                    const response = await fetch("/data/lazer/notifications", { credentials: "same-origin" });
                    if (!response.ok) return;
                    const body = await response.json();
                    this.notifications = (body && body.notifications) || [];
                    this.unreadCount = Number((body && body.unread_count) || 0);
                } catch (e) {
                    // optional
                }
            },
            toggleNotifications() {
                const next = !this.notifOpen;
                this.closeAll();
                this.notifOpen = next;
                if (next) this.loadNotifications();
            },
            async markNotificationsRead() {
                try {
                    const response = await fetch("/data/lazer/notifications/mark-read", {
                        method: "POST",
                        headers: { "Content-Type": "application/json" },
                        credentials: "same-origin",
                        body: JSON.stringify({})
                    });
                    if (response.ok) {
                        this.unreadCount = 0;
                        this.notifications = this.notifications.map(n => Object.assign({}, n, { is_read: true }));
                    }
                } catch (e) {
                    // ignore
                }
            },
            // A few names while typing. Enter still opens the full search page.
            suggest() {
                const query = this.query.trim();

                clearTimeout(this.typing);

                if (query.length < 2) {
                    this.found = [];
                    return;
                }

                this.typing = setTimeout(async () => {
                    const body = await this.apiQuietly("search_players", { q: query, limit: 6 });

                    if (query === this.query.trim()) this.found = (body && body.results) || [];
                }, 200);
            },
            // An empty box still goes to the directory: that page lists
            // everyone, so it is a useful place to end up either way.
            searchPlayers() {
                const query = this.query.trim();

                window.location.href = query
                    ? "/players?q=" + encodeURIComponent(query)
                    : "/players";
            },
            async logout() {
                await fetch("/auth/logout", { method: "POST" });
                window.location.href = "/";
            },
            // A click anywhere else on the page dismisses whatever is open. Clicks inside are left alone rather than
            // stopped: turbo.js listens on the document as well.
            onDocumentClick(event) {
                if (!event.target.closest(".nav-extra, .nav-toggle, .nav-menu")) this.closeAll();
            },
            onKey(event) {
                if (event.key === "Escape") this.closeAll();
            }
        },
        /*
         * A click anywhere else, or Escape, closes the menu. Listening on the
         * document rather than on a blur handler is what makes a click on the
         * page behind it dismiss the menu instead of being swallowed.
         */
        created() {
            this.markSection();
            this.loadNotifications();
        },
        mounted() {
            document.addEventListener("click", this.onDocumentClick);
            document.addEventListener("keydown", this.onKey);
        },
        unmounted() {
            clearTimeout(this.typing);
            document.removeEventListener("click", this.onDocumentClick);
            document.removeEventListener("keydown", this.onKey);
        }
    });
</script>
