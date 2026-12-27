<template id="packs-view">
    <div class="page">
        <site-nav></site-nav>
        <page-head title="Beatmap packs" icon="fas fa-box-open" section="beatmaps" :filters="filters"></page-head>

        <koneko-slot name="page.top"></koneko-slot>

        <section class="card">
            <load-state :loading="loading" :failed="failed" :empty="!shown.length" @retry="load"
                title="No beatmap packs yet" text="Staff bundle beatmaps that go well together into packs."></load-state>

            <ul class="pack-list" v-if="!loading && !failed && shown.length">
                <li v-for="pack in shown" :key="pack.tag">
                    <a class="pack-row" :href="'/packs/' + encodeURIComponent(pack.tag)">
                        <span class="pack-tag">{{ pack.tag }}</span>
                        <span class="pack-name">{{ pack.name }}</span>
                        <span class="muted" v-if="pack.beatmapset_count !== undefined">{{ pack.beatmapset_count }}
                            {{ pack.beatmapset_count === 1 ? "map" : "maps" }}</span>
                        <span class="muted pack-date">{{ fmtDate(pack.date) }}{{ pack.author ? " by " + pack.author : "" }}</span>
                    </a>
                </li>
            </ul>
        </section>

        <koneko-slot name="page.bottom"></koneko-slot>
        <site-footer></site-footer>
    </div>
</template>

<script>
    app.component("packs-view", {
        template: "#packs-view",
        data: () => ({
            loading: true, failed: "", packs: [], type: "",
            names: {
                standard: "Standard", featured_artist: "Featured artist", tournament: "Tournament", loved: "Loved",
                chart: "Charts", theme: "Theme", artist: "Artist"
            }
        }),
        computed: {
            shown() {
                return this.packs.filter(pack => !this.type || pack.type === this.type);
            },
            // Only the kinds that have a pack.
            filters() {
                const types = Object.keys(this.names).filter(type => this.packs.some(pack => pack.type === type));

                if (types.length < 2) return [];

                return [{ label: "All", href: "/packs", active: !this.type }].concat(types.map(type => ({
                    label: this.names[type], href: "/packs?type=" + type, active: this.type === type
                })));
            }
        },
        methods: {
            load() {
                return this.loadFast("packs", () => this.session("GET", "/data/lazer/packs"), body => {
                    this.packs = body.beatmap_packs || [];
                });
            }
        },
        created() {
            this.setTitle("Beatmap packs");
            this.type = new URLSearchParams(window.location.search).get("type") || "";
            this.load();
        }
    });
</script>
