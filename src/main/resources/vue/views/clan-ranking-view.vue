<template id="clan-ranking-view">
    <div class="page">
        <site-nav></site-nav>
        <ranking-head active="clans" :mode="mode"></ranking-head>

        <koneko-slot name="leaderboard.top"></koneko-slot>
        <koneko-slot name="page.top"></koneko-slot>

        <mode-picker :model-value="mode" @update:model-value="pickMode"></mode-picker>

        <section class="card">
            <div class="filters">
                <label class="field field-grow">
                    <span class="field-label">Find a clan</span>
                    <input class="filter-input" type="search" v-model="query" placeholder="Name or tag"
                        maxlength="16" @input="onQuery">
                </label>

                <label class="field">
                    <span class="field-label">Sort by</span>
                    <select-box><select v-model="sort" @change="reset">
                        <option value="pp">Performance</option>
                        <option value="score">Ranked score</option>
                        <option value="members">Members</option>
                        <option value="plays">Play count</option>
                    </select></select-box>
                </label>

                <a class="button button-ghost" href="/clan">{{ $koneko.user ? "My clan" : "Found a clan" }}</a>
            </div>

            <load-state :loading="loading" :failed="failed" :empty="!rows.length" @retry="load"
                :title="query ? 'No clan matches this search' : 'There are no clans yet'"
                :text="query ? 'Try a shorter part of the name, or the tag.'
                    : 'Every player can found one. A clan is ranked by the performance of its members.'"></load-state>

            <rank-podium v-if="!loading && !failed && podium.length" :entries="podium"></rank-podium>

            <table class="table rank-table" v-if="!loading && !failed && rows.length > podium.length">
                <thead>
                    <tr>
                        <th class="rank-cell">Rank</th>
                        <th>Clan</th>
                        <th class="numeric">Members</th>
                        <th class="numeric wide-only">Accuracy</th>
                        <th class="numeric wide-only">Play count</th>
                        <th class="numeric wide-only">Ranked score</th>
                        <th class="numeric">Performance</th>
                    </tr>
                </thead>
                <tbody>
                    <tr class="row-link" v-for="row in rows.slice(podium.length)" :key="row.id">
                        <td class="rank-cell">{{ fmtRank(row.rank) }}</td>
                        <td>
                            <a class="rank-name row-main" :href="'/clans/' + row.id + (mode ? '?mode=' + mode : '')">
                                <span class="clan-tag">{{ row.tag }}</span>
                                <span>{{ row.name }}</span>
                            </a>
                        </td>
                        <td class="numeric">{{ fmtNumber(row.members) }}</td>
                        <td class="numeric wide-only">{{ row.plays ? fmtAccuracy(row.acc) : "-" }}</td>
                        <td class="numeric wide-only">{{ fmtNumber(row.plays) }}</td>
                        <td class="numeric wide-only" :title="fmtNumber(row.rscore)">{{ fmtShort(row.rscore) }}</td>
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
    app.component("clan-ranking-view", {
        template: "#clan-ranking-view",
        data: () => ({
            loading: true, failed: "", rows: [], total: 0, offset: 0, limit: 50, mode: 0, sort: "pp", query: ""
        }),
        computed: {
            podium() {
                return this.podiumOf(this.rows, this.offset).map(row => {
                    const [value, unit] = {
                        score: [this.fmtShort(row.rscore), ""], plays: [this.fmtNumber(row.plays), " plays"],
                        members: [this.fmtNumber(row.members), " members"]
                    }[this.sort] || [this.fmtNumber(row.pp), "pp"];

                    return { href: "/clans/" + row.id + (this.mode ? "?mode=" + this.mode : ""), name: row.name, tag: row.tag,
                        text: this.fmtNumber(row.members) + (row.members === 1 ? " member" : " members"), value, unit };
                });
            }
        },
        methods: {
            onQuery() {
                clearTimeout(this.typing);
                this.typing = setTimeout(() => this.reset(), 250);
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
                const q = this.query.trim();

                this.keepAddress({
                    mode: this.mode, sort: this.sort === "pp" ? "" : this.sort, q: q, offset: this.offset
                });

                return this.loadFast("clans:" + [this.mode, this.sort, this.offset, q].join(":"),
                    () => this.api("get_clan_leaderboard",
                        { mode: this.mode, sort: this.sort, offset: this.offset, limit: this.limit, q: q }),
                    body => {
                        this.rows = body.results || [];
                        this.total = Number(body.count || 0);
                    });
            }
        },
        beforeUnmount() {
            clearTimeout(this.typing);
        },
        created() {
            const query = new URLSearchParams(window.location.search);

            this.setTitle("Clan ranking");
            this.mode = this.modeFromAddress();
            this.query = (query.get("q") || "").slice(0, 16);
            this.offset = Math.max(0, Number(query.get("offset")) || 0);

            if (["score", "members", "plays"].includes(query.get("sort"))) this.sort = query.get("sort");

            this.load();
        }
    });
</script>
