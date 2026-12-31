<template id="tournaments-view">
    <div class="page">
        <site-nav></site-nav>
        <page-head title="Tournaments" icon="fas fa-trophy" section="beatmaps"></page-head>

        <koneko-slot name="page.top"></koneko-slot>

        <section class="card" v-if="cups.length">
            <ul class="pack-list">
                <li v-for="cup in cups" :key="cup.id">
                    <a class="pack-row" :href="'/tournaments/cup/' + cup.id">
                        <span class="pack-name">{{ cup.name }}</span>
                        <span class="muted">{{ cup.teams }} {{ cup.team_size > 1 ? "teams" : "players" }}</span>
                        <span class="muted pack-date">{{ { draft: "Not public", signup: "Sign-up open", running: "Running", finished: "Finished" }[cup.state] }}</span>
                    </a>
                </li>
            </ul>
        </section>

        <section class="card">
            <h2>Map pools</h2>
            <load-state :loading="loading" :failed="failed" :empty="!pools.length" @retry="load"
                title="No map pools yet" text="They appear here as soon as a tournament releases one."></load-state>

            <ul class="pack-list" v-if="!loading && !failed && pools.length">
                <li v-for="pool in pools" :key="pool.id">
                    <a class="pack-row" :href="'/tournaments/' + pool.id">
                        <span class="pack-name">{{ pool.name }}</span>
                        <span class="muted">{{ pool.maps }} {{ pool.maps === 1 ? "map" : "maps" }}</span>
                        <span class="muted pack-date">{{ fmtDate(pool.created_at * 1000) }}</span>
                    </a>
                </li>
            </ul>
        </section>

        <koneko-slot name="page.bottom"></koneko-slot>
        <site-footer></site-footer>
    </div>
</template>

<script>
    app.component("tournaments-view", {
        template: "#tournaments-view",
        data: () => ({ loading: true, failed: "", pools: [], cups: [] }),
        methods: {
            load() {
                return this.loadFast("pools", () => this.api("tournaments/pools"), body => {
                    this.pools = body.pools || [];
                });
            }
        },
        created() {
            this.setTitle("Tournaments");
            this.api("tournaments").then(body => { this.cups = body.tournaments || []; }).catch(() => { });
            this.load();
        }
    });
</script>
