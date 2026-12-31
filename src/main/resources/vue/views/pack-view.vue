<template id="pack-view">
    <div class="page">
        <site-nav></site-nav>
        <page-head :title="pack ? pack.name : 'Beatmap pack'" icon="fas fa-box-open" section="beatmaps"
            :subtitle="pack ? pack.tag + (pack.author ? ', put together by ' + pack.author : '') : ''">
            <a class="button button-small" v-if="download" :href="download" rel="noopener">Download pack</a>
            <a class="button button-ghost button-small" href="/packs">All packs</a>
        </page-head>

        <koneko-slot name="page.top"></koneko-slot>

        <section class="card">
            <load-state :loading="loading" :failed="failed === 'missing' ? '' : failed" :empty="!sets.length || !!failed" @retry="load"
                :title="failed === 'missing' ? 'This pack does not exist' : 'This pack is empty'"></load-state>

            <ul class="set-list" v-if="!loading && !failed && sets.length">
                <li class="set-row row-link" v-for="set in sets" :key="set.id">
                    <span class="play-cover" :style="{ backgroundImage: 'url(&quot;' + coverUrl(set.id, 'list') + '&quot;)' }" aria-hidden="true"></span>
                    <span class="play-main">
                        <a class="play-title row-main" :href="'/beatmapsets/' + set.id">{{ set.title }} <span class="muted">by {{ set.artist }}</span></a>
                        <span class="play-sub"><span class="muted">mapped by {{ set.creator }}</span></span>
                    </span>
                    <span class="set-stars">
                        <span class="star-dot" v-for="map in starsOf(set)" :key="map.id"
                            :style="{ background: starColor(map.difficulty_rating) }"
                            :title="map.version + ' (' + fmtDecimal(map.difficulty_rating) + ')'"></span>
                    </span>
                </li>
            </ul>
        </section>

        <section class="card" v-if="pack && pack.starts_at">
            <div class="comments-head">
                <h2>Ranking</h2>
                <div class="segments" role="group" aria-label="Game mode">
                    <button type="button" v-for="(label, id) in { osu: 'osu!', taiko: 'Taiko', fruits: 'Catch', mania: 'Mania' }" :key="id"
                        :class="{ active: mode === id }" :aria-pressed="mode === id ? 'true' : 'false'" @click="mode = id; loadRanking()">{{ label }}</button>
                </div>
            </div>
            <p class="muted">The best score on each map, added up, from {{ fmtDate(pack.starts_at) }} to {{ fmtDate(pack.ends_at) }}.</p>
            <p class="muted" v-if="ranking && !ranking.length">Nobody has played it yet.</p>
            <div class="table-scroll" v-if="ranking && ranking.length">
                <table class="match-scores">
                    <thead><tr><th>#</th><th>Player</th><th>Score</th><th>Accuracy</th><th>Plays</th></tr></thead>
                    <tbody>
                        <tr v-for="(place, index) in ranking" :key="place.user.id">
                            <td>{{ index + 1 }}</td>
                            <td><country-flag :code="place.user.country_code"></country-flag>
                                <a :href="'/u/' + place.user.id">{{ place.user.username }}</a></td>
                            <td>{{ fmtNumber(place.total_score) }}</td>
                            <td>{{ fmtDecimal(place.hit_accuracy) }}%</td>
                            <td>{{ fmtNumber(place.play_count) }}</td>
                        </tr>
                    </tbody>
                </table>
            </div>
        </section>

        <koneko-slot name="page.bottom"></koneko-slot>
        <site-footer></site-footer>
    </div>
</template>

<script>
    app.component("pack-view", {
        template: "#pack-view",
        data: () => ({ loading: true, failed: "", pack: null, mode: "osu", ranking: null }),
        computed: {
            sets() {
                return (this.pack && this.pack.beatmapsets) || [];
            },
            download() {
                const url = String((this.pack && this.pack.url) || "");

                return /^https?:\/\//.test(url) ? url : "";
            }
        },
        methods: {
            starsOf(set) {
                return (set.beatmaps || []).slice().sort((a, b) => a.difficulty_rating - b.difficulty_rating);
            },
            async loadRanking() {
                try {
                    this.ranking = (await this.session("GET", "/data/lazer/charts/" + this.mode + "?spotlight=" + encodeURIComponent(this.pack.tag))).ranking;
                } catch (e) {
                    this.ranking = null;
                }
            },
            load() {
                const tag = window.location.pathname.split("/")[2];

                return this.loadFast("pack:" + tag, () => this.session("GET", "/data/lazer/packs/" + tag), body => {
                    this.pack = body;
                    if (body.starts_at && !this.ranking) this.loadRanking();
                    this.setTitle(body.name);
                });
            }
        },
        created() {
            this.setTitle("Beatmap pack");
            this.load();
        }
    });
</script>
