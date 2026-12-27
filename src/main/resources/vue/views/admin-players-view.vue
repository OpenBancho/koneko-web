<template id="admin-players-view">
    <div class="admin-page">
        <header class="admin-head">
            <h1>Players</h1>
            <p class="muted">Every account, also the restricted ones. Open a player to see more or to act.</p>
        </header>

        <section class="card">
            <form class="admin-search" role="search" @submit.prevent="find">
                <input class="filter-input" type="search" v-model="search" aria-label="Name or number"
                    placeholder="Part of a name, or a player number">
                <button class="button" type="submit">Search</button>
            </form>

            <div class="mode-tabs" role="group" aria-label="Show">
                <button class="mode-tab" type="button" v-for="(label, id) in filters" :key="id"
                    :class="{ active: filter === id }" :aria-pressed="filter === id ? 'true' : 'false'"
                    @click="show(id)">{{ label }}</button>
            </div>
        </section>

        <section class="card">
            <load-state :loading="loading" :failed="failed" :empty="!players.length" :rows="8" title="No account matches that"
                @retry="load"></load-state>

            <template v-if="!loading && !failed && players.length">
                <p class="muted small">{{ fmtNumber(count) }} {{ count === 1 ? "player" : "players" }}</p>

                <table class="table admin-players">
                    <thead>
                        <tr><th>Player</th><th>Status</th><th class="is-extra">Role</th><th class="is-extra">Joined</th><th class="is-extra">Last seen</th></tr>
                    </thead>
                    <tbody>
                        <!-- The link covers the whole row, so a middle click and the keyboard work as well. -->
                        <tr v-for="player in players" :key="player.id">
                            <td>
                                <a class="admin-players-link" :href="'/admin/players/' + player.id">
                                    <span class="admin-players-avatar">
                                        <img :src="avatarOf(player.id)" alt="" loading="lazy" width="32" height="32">
                                        <span class="admin-dot is-online" v-if="player.online" title="Online"></span>
                                    </span>
                                    <span :class="flagClass(player.country)" v-if="flagClass(player.country)"
                                        :title="countryName(player.country)"></span>
                                    <span class="admin-players-name">{{ player.name }}</span>
                                </a>
                            </td>
                            <td>
                                <span class="admin-badges">
                                    <span class="admin-badge is-bad" v-if="player.restricted">Restricted</span>
                                    <span class="admin-badge is-warn" v-if="player.silenced">Silenced</span>
                                    <span class="admin-badge is-good" v-if="player.supporter">Supporter</span>
                                </span>
                            </td>
                            <td class="muted is-extra">{{ role(player) }}</td>
                            <td class="muted is-extra">{{ fmtDate(player.creation_time) }}</td>
                            <td class="muted is-extra">{{ player.online ? "online" : fmtRelative(player.latest_activity) }}</td>
                        </tr>
                    </tbody>
                </table>
            </template>

            <page-pager v-if="!failed" :offset="offset" :limit="limit" :total="count" @go="go"></page-pager>
        </section>
    </div>
</template>

<script>
    /** The players a moderator works with. Unlike the public list it also shows restricted accounts. */
    app.component("admin-players-view", {
        template: "#admin-players-view",
        data: () => ({
            loading: true, failed: "", search: "", filter: "all", players: [], count: 0, offset: 0, limit: 25, run: 0,
            filters: {
                all: "Everyone", online: "Online", restricted: "Restricted", silenced: "Silenced",
                supporters: "Supporters", staff: "Staff"
            }
        }),
        methods: {
            /** The highest role that says something; being verified is the normal case. */
            role(player) {
                const roles = (player.roles || []).filter(role => role !== "verified" && role !== "supporter");

                return roles.length ? roles[0].replace(/_/g, " ") : "";
            },
            async load() {
                const run = ++this.run;

                this.loading = true;
                this.failed = "";
                this.keepAddress({ q: this.search.trim(), show: this.filter === "all" ? "" : this.filter, from: this.offset });

                try {
                    const answer = await this.session("GET", "/admin/api/players?" + new URLSearchParams({
                        q: this.search.trim(), filter: this.filter, offset: this.offset, limit: this.limit
                    }));

                    if (run !== this.run) return;

                    this.players = answer.results;
                    this.count = answer.count;
                } catch (e) {
                    if (run === this.run) this.failed = e.message;
                } finally {
                    if (run === this.run) this.loading = false;
                }
            },
            find() {
                this.go(0);
            },
            show(filter) {
                this.filter = filter;
                this.go(0);
            },
            go(offset) {
                this.offset = offset;
                this.load();
            }
        },
        created() {
            const query = new URLSearchParams(window.location.search);

            this.search = query.get("q") || "";
            this.filter = this.filters[query.get("show")] ? query.get("show") : "all";
            this.offset = Math.max(0, parseInt(query.get("from"), 10) || 0);
            this.setTitle("Players");
            this.load();
        }
    });
</script>
