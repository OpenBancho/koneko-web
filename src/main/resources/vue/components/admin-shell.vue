<template id="admin-shell">
    <div class="page">
        <site-nav></site-nav>
        <page-head title="Staff panel" icon="fas fa-shield-alt"></page-head>

        <div class="admin-layout">
            <!-- The narrow column. Which entries exist is the API's decision, not
                 this component's: a nominator has one section, a developer has a
                 different one, and neither is told about the other. -->
            <aside class="admin-side">
                <div class="admin-side-group" v-for="group in groups" :key="group.label">
                    <span class="admin-side-title" v-if="group.label">{{ group.label }}</span>
                    <a class="admin-side-link" v-for="item in group.items" :key="item.id"
                        :href="item.href" :class="{ 'is-active': item.id === section }"
                        :aria-current="item.id === section ? 'page' : null">
                        <i :class="item.icon" aria-hidden="true">{{ item.letters }}</i>
                        <span class="admin-side-label">{{ item.label }}</span>
                    </a>
                </div>
                <div class="admin-side-group admin-side-plugins">
                    <span class="admin-side-title">Plugins</span>
                    <koneko-slot name="admin.menu"></koneko-slot>
                </div>
            </aside>

            <main class="admin-main">
                <div class="skeleton-rows" v-if="loading">
                    <div class="skeleton skeleton-row" v-for="n in 4" :key="n"></div>
                </div>

                <section class="card" v-else-if="error">
                    <p class="muted">{{ error }}</p>
                </section>

                <!-- The page itself, handed what the caller may do so it can hide
                     the buttons it must not offer. -->
                <slot v-else :access="access" :can="can"></slot>
            </main>
        </div>

        <site-footer></site-footer>
    </div>
</template>

<script>
    /**
     * The frame every staff page sits in: the navigation bar, the narrow section
     * column, and the page.
     *
     * The sidebar is built from /admin/api/access rather than from the privilege
     * bits in the session, because the bitmask is the API's to interpret. Two
     * copies of an access rule drift apart the first time a role changes, and the
     * copy living in the browser is the one that would be wrong.
     *
     * Hiding a section is a courtesy, not a defence. Every endpoint behind these
     * pages authorises its caller again.
     */
    app.component("admin-shell", {
        template: "#admin-shell",
        props: {
            // Which sidebar entry to mark as current.
            section: { type: String, default: "" }
        },
        data: () => ({
            loading: true,
            error: "",
            access: { roles: [], sections: [], actions: [] }
        }),
        computed: {
            groups() {
                const sections = this.access.sections || [];

                const all = [
                    { label: "", items: [
                        { id: "overview", label: "Overview", href: "/admin", icon: "fas fa-home" }
                    ] },
                    { label: "Community", items: [
                        { id: "players", needs: "moderation", label: "Players", href: "/admin/players", icon: "fas fa-user-shield" },
                        { id: "appeals", needs: "moderation", label: "Appeals", href: "/admin/appeals", icon: "fas fa-balance-scale" },
                        { id: "wipes", label: "Wipes", href: "/admin/wipes", icon: "fas fa-history" },
                        { id: "groups", label: "Groups", href: "/admin/groups", icon: "fas fa-users" },
                        { id: "logs", label: "Logs", href: "/admin/logs", icon: "fas fa-clipboard-list" },
                        { id: "chat", label: "Chat", href: "/admin/chat", icon: "fas fa-comments" }
                    ] },
                    { label: "Content", items: [
                        { id: "requests", label: "Requests", href: "/admin/requests", icon: "fas fa-music" },
                        { id: "tournaments", needs: "pools", label: "Tournaments", href: "/admin/tournaments", icon: "fas fa-trophy" },
                        { id: "pools", label: "Map pools", href: "/admin/pools", icon: "fas fa-list-ol" },
                        { id: "daily", label: "Daily challenge", href: "/admin/daily", icon: "fas fa-calendar-day" },
                        { id: "content", label: "Pages and posts", href: "/admin/content", icon: "fas fa-newspaper" }
                    ] },
                    { label: "Look", items: [
                        { id: "site", label: "Customize", href: "/admin/site", icon: "fas fa-paint-brush" },
                        { id: "themes", label: "Themes", href: "/admin/themes", icon: "fas fa-palette" }
                    ] },
                    { label: "System", items: [
                        { id: "settings", label: "Settings", href: "/admin/settings", icon: "fas fa-sliders-h" },
                        { id: "performance", label: "Performance", href: "/admin/performance", icon: "icon-letters", letters: "PP" },
                        { id: "server", label: "Server", href: "/admin/server", icon: "fas fa-server" },
                        { id: "backups", label: "Backups", href: "/admin/backups", icon: "fas fa-database" },
                        { id: "marketplace", label: "Marketplace", href: "/admin/marketplace", icon: "fas fa-store" }
                    ] }
                ];

                // Overview is always there so the panel is never an empty frame.
                //
                // Themes is the one entry the API does not describe, because the theme
                // engine belongs to the website rather than to bancho.jar. It follows the
                // roles the API does report, so the rule still comes from one place, and
                // /admin/api/themes checks the privileges again regardless. The marketplace and
                // the backups are the same, for developers only.
                const mayOpen = item => item.id === "overview"
                    || (["marketplace", "backups"].includes(item.id) && this.hasRole("developer"))
                    || (["site", "settings", "themes", "daily", "content"].includes(item.id) && this.mayManageThemes)
                    || sections.indexOf(item.needs || item.id) !== -1;

                return all.map(group => ({ label: group.label, items: group.items.filter(mayOpen) }))
                    .filter(group => group.items.length);
            },

            mayManageThemes() {
                return this.hasRole("administrator") || this.hasRole("developer");
            }
        },
        methods: {
            hasRole(name) {
                return (this.access.roles || []).some(role => String(role).toLowerCase() === name);
            },
            can(action) {
                return (this.access.actions || []).indexOf(action) !== -1;
            },
            async load() {
                try {
                    const answer = await this.session("GET", "/admin/api/access");

                    this.access = answer || { roles: [], sections: [], actions: [] };
                } catch (e) {
                    this.error = e.message || "The panel could not be loaded.";
                } finally {
                    this.loading = false;
                    // On a phone the menu is a row that scrolls sideways.
                    this.$nextTick(() => {
                        const side = this.$el.querySelector(".admin-side");

                        this.centreTab(side, side && side.querySelector(".is-active"));
                    });
                }
            }
        },
        created() {
            this.load();
        }
    });
</script>
