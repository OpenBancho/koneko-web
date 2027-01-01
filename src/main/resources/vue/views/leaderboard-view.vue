<template id="leaderboard-view">
    <div class="page">
        <site-nav></site-nav>

        <ranking-head active="players" :mode="mode"></ranking-head>

        <koneko-slot name="leaderboard.top"></koneko-slot>
        <koneko-slot name="page.top"></koneko-slot>

        <mode-picker :model-value="mode" @update:model-value="pickMode"></mode-picker>

        <section class="card">
            <!-- The players of one country are this ranking with the country set, under a heading of their own. -->
            <div class="country-head" v-if="country">
                <country-flag :code="country"></country-flag>
                <div>
                    <h2>{{ countryName(country) }}</h2>
                    <p class="muted">{{ fmtNumber(total) }} {{ total === 1 ? "player" : "players" }} in this ranking</p>
                </div>
                <a class="button button-ghost button-small" href="/leaderboard/countries">All countries</a>
            </div>

            <div class="filters">
                <label class="field" v-if="countries.length || country">
                    <span class="field-label">Country</span>
                    <select-box><select v-model="country" @change="reset">
                        <option value="">All countries</option>
                        <option v-for="entry in countryOptions" :key="entry.country" :value="entry.country" :data-flag="flagClass(entry.country)">{{
                            entry.name }}{{ entry.players ? " (" + fmtNumber(entry.players) + ")" : "" }}</option>
                    </select></select-box>
                </label>

                <label class="field">
                    <span class="field-label">Sort by</span>
                    <select-box><select v-model="sort" @change="reset">
                        <option value="pp">Performance</option>
                        <option value="score">Ranked score</option>
                        <option value="acc">Accuracy</option>
                        <option value="plays">Play count</option>
                    </select></select-box>
                </label>

                <button class="button button-ghost" type="button" v-if="country || sort !== 'pp'" @click="clear">
                    Reset filters
                </button>
            </div>

            <load-state :loading="loading" :failed="failed" :empty="!rows.length" @retry="load"
                :title="country ? 'Nobody from ' + countryName(country) + ' is ranked in this mode'
                    : 'Nobody has set a score in this mode yet'"
                text="Set a score on a ranked beatmap and you are the first one here."></load-state>

            <rank-podium v-if="!loading && !failed && podium.length" :entries="podium"></rank-podium>

            <table class="table rank-table" v-if="!loading && !failed && rows.length > podium.length">
                <thead>
                    <tr>
                        <th class="rank-cell">Rank</th>
                        <th>Player</th>
                        <th class="numeric wide-only">Accuracy</th>
                        <th class="numeric wide-only">Play count</th>
                        <th class="numeric wide-only">Ranked score</th>
                        <th class="numeric wide-only extra-only">Max combo</th>
                        <th class="numeric">Performance</th>
                    </tr>
                </thead>
                <tbody>
                    <tr class="row-link" v-for="(row, index) in rows.slice(podium.length)" :key="row.id || index">
                        <td class="rank-cell">#{{ fmtNumber(row.rank || offset + podium.length + index + 1) }}</td>
                        <td>
                            <span class="rank-name">
                                <a class="rank-flag" :href="'/leaderboard?country=' + row.country + (mode ? '&mode=' + mode : '')"
                                    v-if="flagClass(row.country)" :aria-label="'Players from ' + (countryName(row.country) || row.country)"><country-flag :code="row.country"></country-flag></a>
                                <img class="rank-avatar" :src="avatarOf(row.id)" alt="" width="28" height="28" loading="lazy">
                                <clan-tag :clan="row.clan"></clan-tag>
                                <a class="row-main" :href="'/u/' + row.id + (mode ? '?mode=' + mode : '')">{{ row.name }}</a>
                                <a class="group-badge group-badge-small" v-for="group in row.groups || []"
                                    :key="group.id" :href="'/groups/' + group.id" :style="groupStyle(group)" :title="group.name">
                                    <span v-if="group.icon">{{ group.icon }}</span><span>{{ group.name }}</span>
                                </a>
                            </span>
                        </td>
                        <td class="numeric wide-only" :class="{ 'rank-main': sort === 'acc' }">{{ fmtAccuracy(row.acc) }}</td>
                        <td class="numeric wide-only" :class="{ 'rank-main': sort === 'plays' }">{{ fmtNumber(row.plays) }}</td>
                        <td class="numeric wide-only" :class="{ 'rank-main': sort === 'score' }"
                            :title="fmtNumber(row.rscore)">{{ fmtShort(row.rscore) }}</td>
                        <td class="numeric wide-only extra-only">{{ fmtNumber(row.max_combo) }}x</td>
                        <td class="numeric" :class="{ 'rank-main': sort === 'pp' }">{{ fmtNumber(row.pp) }}</td>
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
    app.component("leaderboard-view", {
        template: "#leaderboard-view",
        data: () => ({
            loading: true, failed: "", rows: [], countries: [], total: 0, offset: 0, limit: 50,
            mode: 0, country: "", sort: "pp"
        }),
        computed: {
            podium() {
                return this.podiumOf(this.rows, this.offset).map(row => {
                    const [value, unit] = {
                        score: [this.fmtShort(row.rscore), ""], plays: [this.fmtNumber(row.plays), " plays"],
                        acc: [this.fmtAccuracy(row.acc), ""]
                    }[this.sort] || [this.fmtNumber(row.pp), "pp"];

                    return {
                        href: "/u/" + row.id + (this.mode ? "?mode=" + this.mode : ""), name: row.name, avatar: this.avatarOf(row.id),
                        country: row.country, clan: row.clan, text: this.sort === "acc" ? "" : this.fmtAccuracy(row.acc), value, unit
                    };
                });
            },
            // By name, with the picked one in it even when nobody from there is ranked in this mode.
            countryOptions() {
                const list = this.countries.slice();

                if (this.country && !list.some(entry => entry.country === this.country)) {
                    list.push({ country: this.country });
                }

                return list.map(entry => Object.assign({ name: this.countryName(entry.country) }, entry))
                    .filter(entry => entry.name)
                    .sort((left, right) => left.name.localeCompare(right.name));
            }
        },
        methods: {
            pickMode(mode) {
                this.mode = mode;
                this.reset();
            },
            clear() {
                this.country = "";
                this.sort = "pp";
                this.reset();
            },
            // Any filter change puts the reader back on the first page.
            reset() {
                this.offset = 0;
                this.load();
            },
            go(offset) {
                this.offset = offset;
                this.load();
            },
            load() {
                this.keepAddress({
                    mode: this.mode, country: this.country, sort: this.sort === "pp" ? "" : this.sort,
                    offset: this.offset
                });

                return this.loadFast("leaderboard:" + [this.mode, this.country, this.sort, this.offset].join(":"),
                    async () => {
                        // The country filter may fail on its own; the ranking still shows.
                        const [leaderboard, countries] = await Promise.all([
                            this.api("get_leaderboard", {
                                mode: this.mode, sort: this.sort, country: this.country,
                                offset: this.offset, limit: this.limit
                            }),
                            this.apiQuietly("get_countries", { mode: this.mode })
                        ]);

                        return { leaderboard: leaderboard, countries: (countries && countries.countries) || [] };
                    },
                    body => {
                        this.rows = body.leaderboard.results || [];
                        this.total = Number(body.leaderboard.count || this.rows.length);
                        this.countries = body.countries;
                    });
            }
        },
        created() {
            const query = new URLSearchParams(window.location.search);
            const country = (query.get("country") || "").toLowerCase();

            this.setTitle("Leaderboard");
            this.mode = this.modeFromAddress();
            this.offset = Math.max(0, Number(query.get("offset")) || 0);

            if (/^[a-z]{2}$/.test(country)) this.country = country;
            if (["score", "acc", "plays"].includes(query.get("sort"))) this.sort = query.get("sort");

            this.load();
        }
    });
</script>
