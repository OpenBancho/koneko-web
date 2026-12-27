<template id="admin-overview-view">
    <div class="admin-page">
        <header class="admin-head">
            <h1>Overview</h1>
            <p class="muted">Every action here is written to the staff log with your name on it.</p>
            <p class="admin-badges">
                <span class="admin-badge" v-for="role in access.roles" :key="role">{{ role.replace(/_/g, " ") }}</span>
            </p>
        </header>

        <section class="card" v-if="anticheatMissing">
            <h3>The anticheat is not installed</h3>
            <p class="small">Cheat checks are off.</p>
            <div class="admin-action-row">
                <a class="button button-small" href="/admin/marketplace">Open the marketplace</a>
                <button class="button button-ghost button-small" type="button" @click="hideAnticheat">Don't show again</button>
            </div>
        </section>

        <!-- Only the sections this account actually has are offered, so the panel
             never advertises a door that will not open. -->
        <dl class="figure-row" v-if="summary">
            <div v-for="figure in figures" :key="figure.label">
                <dt>{{ figure.label }}</dt>
                <dd>{{ fmtNumber(figure.value) }}</dd>
            </div>
        </dl>

        <nav class="card entry-list" aria-label="Sections" v-if="entries.length">
            <a class="entry" v-for="entry in entries" :key="entry.id" :href="entry.href">
                <span class="service-icon" aria-hidden="true"><i :class="entry.icon"></i></span>
                <span class="entry-text">
                    <strong>{{ entry.label }}</strong>
                    <span class="muted small">{{ entry.hint }}</span>
                </span>
                <i class="fas fa-chevron-right" aria-hidden="true"></i>
            </a>
        </nav>
    </div>
</template>

<script>
    /**
     * The landing page of the panel.
     *
     * A nominator sees one card here and a developer sees four, which is the
     * point: the first screen should tell you what your role is for without
     * making you discover it by clicking.
     *
     * This view reads the access document itself rather than taking it from the
     * shell's slot, because it needs the section list outside the template. The
     * request is the same one the shell makes and is served from the same short
     * lived session, so the second call is cheap.
     *
     * The counters only appear for accounts allowed to read server statistics.
     * Failing to fetch them is not worth an error message, so it stays silent.
     */
    app.component("admin-overview-view", {
        template: "#admin-overview-view",
        props: {
            /**
             * Handed down by admin-panel-view, which owns the shell now.
             *
             * The default refuses everything: a section rendered without it shows
             * no action buttons at all, which is the safe way to be wrong.
             */
            can: { type: Function, default: () => () => false }
        },
        data: () => ({
            access: { roles: [], sections: [], actions: [] },
            summary: null,
            anticheatMissing: false
        }),
        computed: {
            figures() {
                return [
                    { label: "Players online", value: this.summary.online_players },
                    { label: "Registered accounts", value: this.summary.registered_players },
                    { label: "Restricted", value: this.summary.restricted_players },
                    { label: "Silenced", value: this.summary.silenced_players }
                ];
            },
            entries() {
                const sections = this.access.sections || [];

                return [
                    {
                        id: "requests",
                        label: "Requests",
                        icon: "fas fa-music",
                        href: "/admin/requests",
                        hint: "Maps waiting on a rank decision"
                    },
                    {
                        id: "moderation",
                        label: "Players",
                        icon: "fas fa-user-shield",
                        href: "/admin/players",
                        hint: "Find a player and act on them"
                    },
                    {
                        id: "logs",
                        label: "Logs",
                        icon: "fas fa-clipboard-list",
                        href: "/admin/logs",
                        hint: "What staff did and players reported"
                    },
                    {
                        id: "server",
                        label: "Server",
                        icon: "fas fa-server",
                        href: "/admin/server",
                        hint: "Memory, threads and load"
                    }
                ].filter(entry => sections.indexOf(entry.id) !== -1);
            }
        },
        methods: {
            async loadSummary() {
                try {
                    this.summary = await this.session("GET", "/admin/api/system");
                } catch (e) {
                    this.summary = null;
                }
            },
            /** Only a developer can do something about it, so only a developer is told. */
            async checkAnticheat() {
                const developer = (this.access.roles || []).some(role => String(role).toLowerCase() === "developer");

                if (!developer || localStorage.getItem("koneko.hide-anticheat-notice")) return;

                try {
                    const market = await this.session("GET", "/admin/api/marketplace");
                    const anticheat = market.plugins.find(plugin => plugin.id === "anticheat");

                    this.anticheatMissing = !anticheat || !anticheat.installed;
                } catch (e) {
                    this.anticheatMissing = false;
                }
            },
            hideAnticheat() {
                localStorage.setItem("koneko.hide-anticheat-notice", "1");
                this.anticheatMissing = false;
            },
            async load() {
                try {
                    this.access = await this.session("GET", "/admin/api/access")
                        || { roles: [], sections: [], actions: [] };

                    if ((this.access.sections || []).indexOf("server") !== -1) {
                        await this.loadSummary();
                    }

                    await this.checkAnticheat();
                } catch (e) {
                    this.access = { roles: [], sections: [], actions: [] };
                }
            }
        },
        created() {
            this.setTitle("Staff panel");
            this.load();
        }
    });
</script>
