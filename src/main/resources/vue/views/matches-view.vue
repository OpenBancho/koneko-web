<template id="matches-view">
    <div class="page">
        <site-nav></site-nav>
        <page-head :title="player ? 'Matches of ' + player : 'Matches'" icon="fas fa-users" section="community"
            subtitle="Multiplayer matches that were played here"></page-head>

        <koneko-slot name="page.top"></koneko-slot>

        <section class="card">
            <load-state :loading="loading" :failed="failed === 'missing' ? '' : failed" :empty="!matches.length" @retry="load"
                title="No matches yet" text="A match appears here once its first map was played."></load-state>

            <ul class="pack-list" v-if="!loading && !failed && matches.length">
                <li v-for="match in matches" :key="match.id">
                    <a class="pack-row" :href="'/matches/' + match.id">
                        <span class="pack-name">{{ match.name }}</span>
                        <span class="muted">{{ match.lazer ? "lazer" : "stable" }}</span>
                        <span class="muted">{{ match.games }} {{ match.games === 1 ? "map" : "maps" }}</span>
                        <span class="muted pack-date">{{ fmtDate(match.created_at * 1000) }}</span>
                    </a>
                </li>
            </ul>

            <page-pager v-if="!failed" :offset="offset" :limit="limit" :total="count" @go="go"></page-pager>
        </section>

        <koneko-slot name="page.bottom"></koneko-slot>
        <site-footer></site-footer>
    </div>
</template>

<script>
    app.component("matches-view", {
        template: "#matches-view",
        data() {
            const query = new URLSearchParams(window.location.search);

            return {
                loading: true, failed: "", matches: [], count: 0, limit: 25,
                player: query.get("player") || "", offset: Math.max(0, parseInt(query.get("from"), 10) || 0)
            };
        },
        methods: {
            load() {
                return this.loadFast("matches:" + this.player + ":" + this.offset,
                    () => this.api("get_matches", { name: this.player, offset: this.offset, limit: this.limit }), body => {
                        this.matches = body.results || [];
                        this.count = body.count || 0;
                    });
            },
            go(offset) {
                this.offset = offset;
                this.keepAddress({ player: this.player, from: offset });
                this.load();
            }
        },
        created() {
            this.setTitle("Matches");
            this.load();
        }
    });
</script>
