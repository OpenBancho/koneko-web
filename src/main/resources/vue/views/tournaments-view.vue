<template id="tournaments-view">
    <div class="page">
        <site-nav></site-nav>
        <page-head title="Map pools" icon="fas fa-trophy" section="beatmaps"
            subtitle="The beatmaps of our tournaments"></page-head>

        <koneko-slot name="page.top"></koneko-slot>

        <section class="card">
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
        data: () => ({ loading: true, failed: "", pools: [] }),
        methods: {
            load() {
                return this.loadFast("pools", () => this.api("tournaments/pools"), body => {
                    this.pools = body.pools || [];
                });
            }
        },
        created() {
            this.setTitle("Map pools");
            this.load();
        }
    });
</script>
