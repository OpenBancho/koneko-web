<template id="country-ranking-view">
    <div class="page">
        <site-nav></site-nav>
        <ranking-head active="countries" :mode="mode"></ranking-head>

        <koneko-slot name="leaderboard.top"></koneko-slot>
        <koneko-slot name="page.top"></koneko-slot>

        <mode-picker :model-value="mode" @update:model-value="pickMode"></mode-picker>

        <section class="card">
            <div class="filters">
                <label class="field">
                    <span class="field-label">Sort by</span>
                    <select-box><select v-model="sort" @change="reset">
                        <option value="pp">Performance</option>
                        <option value="score">Ranked score</option>
                        <option value="players">Active players</option>
                        <option value="plays">Play count</option>
                    </select></select-box>
                </label>
            </div>

            <load-state :loading="loading" :failed="failed" :empty="!rows.length" @retry="load"
                title="No country has a score yet"
                text="A country appears here as soon as one of its players sets a score in this mode."></load-state>

            <rank-podium v-if="!loading && !failed && podium.length" :entries="podium"></rank-podium>

            <table class="table rank-table" v-if="!loading && !failed && rows.length > podium.length">
                <thead>
                    <tr>
                        <th class="rank-cell">Rank</th>
                        <th>Country</th>
                        <th class="numeric">Players</th>
                        <th class="numeric wide-only">Play count</th>
                        <th class="numeric wide-only">Ranked score</th>
                        <th class="numeric wide-only">Average pp</th>
                        <th class="numeric">Performance</th>
                    </tr>
                </thead>
                <tbody>
                    <tr class="row-link" v-for="row in rows.slice(podium.length)" :key="row.country">
                        <td class="rank-cell">#{{ fmtNumber(row.rank) }}</td>
                        <td>
                            <a class="rank-name row-main" :href="playersOf(row.country)">
                                <country-flag :code="row.country"></country-flag>
                                <span>{{ countryName(row.country) }}</span>
                            </a>
                        </td>
                        <td class="numeric">{{ fmtNumber(row.players) }}</td>
                        <td class="numeric wide-only">{{ fmtNumber(row.plays) }}</td>
                        <td class="numeric wide-only" :title="fmtNumber(row.rscore)">{{ fmtShort(row.rscore) }}</td>
                        <td class="numeric wide-only">{{ fmtNumber(Math.round(row.avg_pp)) }}</td>
                        <td class="numeric rank-main">{{ fmtNumber(row.pp) }}</td>
                    </tr>
                </tbody>
            </table>

            <page-pager :offset="offset" :limit="limit" :total="total" @go="go"></page-pager>
        </section>

        <koneko-slot name="page.bottom"></koneko-slot>
        <koneko-slot name="leaderboard.bottom"></koneko-slot>
        <site-footer></site-footer>
    </div>
</template>

<script>
    app.component("country-ranking-view", {
        template: "#country-ranking-view",
        data: () => ({ loading: true, failed: "", rows: [], total: 0, offset: 0, limit: 50, mode: 0, sort: "pp" }),
        computed: {
            podium() {
                return this.podiumOf(this.rows, this.offset).map(row => {
                    const [value, unit] = {
                        score: [this.fmtShort(row.rscore), ""], plays: [this.fmtNumber(row.plays), " plays"],
                        players: [this.fmtNumber(row.players), " players"]
                    }[this.sort] || [this.fmtNumber(row.pp), "pp"];

                    return { href: this.playersOf(row.country), name: this.countryName(row.country), flag: row.country,
                        text: this.fmtNumber(row.players) + (row.players === 1 ? " player" : " players"), value, unit };
                });
            }
        },
        methods: {
            // The players of one country are the player ranking with its country filter set.
            playersOf(country) {
                return "/leaderboard?" + (this.mode ? "mode=" + this.mode + "&" : "") + "country=" + country;
            },
            pickMode(mode) {
                this.mode = mode;
                this.reset();
            },
            reset() {
                this.offset = 0;
                this.load();
            },
            go(offset) {
                this.offset = offset;
                this.load();
            },
            load() {
                this.keepAddress({ mode: this.mode, sort: this.sort === "pp" ? "" : this.sort, offset: this.offset });

                return this.loadFast("countries:" + [this.mode, this.sort, this.offset].join(":"),
                    () => this.api("get_country_leaderboard",
                        { mode: this.mode, sort: this.sort, offset: this.offset, limit: this.limit }),
                    body => {
                        this.rows = body.results || [];
                        this.total = Number(body.count || 0);
                    });
            }
        },
        created() {
            const query = new URLSearchParams(window.location.search);

            this.setTitle("Country ranking");
            this.mode = this.modeFromAddress();
            this.offset = Math.max(0, Number(query.get("offset")) || 0);

            if (["score", "players", "plays"].includes(query.get("sort"))) this.sort = query.get("sort");

            this.load();
        }
    });
</script>
