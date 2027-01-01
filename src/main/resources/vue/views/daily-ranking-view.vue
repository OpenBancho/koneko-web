<template id="daily-ranking-view">
    <div class="page">
        <site-nav></site-nav>
        <ranking-head active="daily"></ranking-head>

        <koneko-slot name="leaderboard.top"></koneko-slot>
        <koneko-slot name="page.top"></koneko-slot>

        <section class="card" v-if="!days.length">
            <load-state :loading="loading" :failed="failed" empty @retry="load"
                title="There has been no daily challenge yet"
                text="Staff pick one map per day. It is played in lazer, from the main menu, and its ranking shows up here."></load-state>
        </section>

        <template v-else>
            <section class="card daily-hero" :style="coverStyle">
                <div class="daily-hero-text">
                    <p class="daily-hero-date">{{ dayName(date) }}{{ date === today ? ", still running" : "" }}</p>
                    <h2><a :href="mapHref">{{ map.title || "Daily challenge" }}</a></h2>
                    <p v-if="map.artist">by {{ map.artist }}</p>
                    <p class="daily-hero-facts" v-if="beatmap.id">
                        <span class="star-pill" :style="{ background: starColor(beatmap.difficulty_rating) }">
                            <i class="fas fa-star" aria-hidden="true"></i> {{ fmtDecimal(beatmap.difficulty_rating) }}</span>
                        <span>{{ beatmap.version }}</span>
                        <span>{{ fmtLength(beatmap.total_length) }}</span>
                        <span v-if="required.length">Mods: {{ required.join(", ") }}</span>
                    </p>
                </div>

                <label class="field">
                    <span class="field-label">Day</span>
                    <select-box><select v-model="date" @change="loadDay">
                        <option v-for="day in days" :key="day.date" :value="day.date">{{ dayName(day.date) }} ({{
                            fmtNumber(day.players) }})</option>
                    </select></select-box>
                </label>
            </section>

            <section class="card">
                <load-state :loading="loading" :failed="failed" :empty="!scores.length" @retry="loadDay"
                    title="Nobody has played this challenge yet"
                    text="Every player's best score of the day counts."></load-state>

                <table class="table rank-table" v-if="!loading && !failed && scores.length">
                    <thead>
                        <tr>
                            <th class="rank-cell">Rank</th>
                            <th>Player</th>
                            <th class="numeric wide-only">Mods</th>
                            <th class="numeric wide-only">Accuracy</th>
                            <th class="numeric wide-only">Max combo</th>
                            <th class="numeric">Score</th>
                        </tr>
                    </thead>
                    <tbody>
                        <tr class="row-link" v-for="score in scores" :key="score.user.id">
                            <td class="rank-cell">#{{ fmtNumber(score.rank) }}</td>
                            <td>
                                <span class="rank-name">
                                    <country-flag :code="score.user.country_code"></country-flag>
                                    <img class="rank-avatar" :src="avatarOf(score.user.id)" alt="" width="28" height="28" loading="lazy">
                                    <a class="row-main" :href="'/u/' + score.user.id">{{ score.user.username }}</a>
                                </span>
                            </td>
                            <td class="numeric wide-only">{{ modsOf(score.mods).join(" ") || "None" }}</td>
                            <td class="numeric wide-only">{{ fmtAccuracy(score.accuracy) }}</td>
                            <td class="numeric wide-only">{{ fmtNumber(score.max_combo) }}x</td>
                            <td class="numeric rank-main">{{ fmtNumber(score.total_score) }}</td>
                        </tr>
                    </tbody>
                </table>
            </section>
        </template>

        <koneko-slot name="page.bottom"></koneko-slot>
        <koneko-slot name="leaderboard.bottom"></koneko-slot>
        <site-footer></site-footer>
    </div>
</template>

<script>
    app.component("daily-ranking-view", {
        template: "#daily-ranking-view",
        data: () => ({ loading: true, failed: "", days: [], date: "", challenge: {}, beatmap: {}, scores: [] }),
        computed: {
            today() {
                return new Date().toISOString().slice(0, 10);
            },
            map() {
                return this.beatmap.beatmapset || {};
            },
            mapHref() {
                return "/beatmapsets/" + (this.beatmap.beatmapset_id || this.map.id || "") + "#" + (this.beatmap.id || "");
            },
            required() {
                return this.modsOf(this.challenge.required_mods);
            },
            coverStyle() {
                const set = this.beatmap.beatmapset_id || this.map.id;

                return set ? { backgroundImage: 'url("' + this.coverUrl(set, "cover") + '")' } : null;
            }
        },
        methods: {
            modsOf(mods) {
                return (mods || []).map(mod => mod.acronym || mod);
            },
            dayName(date) {
                return new Date(date + "T00:00:00Z").toLocaleDateString(undefined,
                    { day: "numeric", month: "long", year: "numeric", timeZone: "UTC" });
            },
            async load() {
                await this.loadFast("daily", () => this.session("GET", "/data/lazer/daily?limit=60"), body => {
                    this.days = body;
                });

                if (!this.days.length) return;

                const asked = new URLSearchParams(window.location.search).get("date");

                this.date = this.days.some(day => day.date === asked) ? asked : this.days[0].date;
                this.loadDay();
            },
            loadDay() {
                this.keepAddress({ date: this.date === this.days[0].date ? "" : this.date });

                return this.loadFast("daily:" + this.date,
                    () => this.session("GET", "/data/lazer/daily/" + this.date + "?limit=100"),
                    body => {
                        this.challenge = body.challenge;
                        this.beatmap = body.beatmap || {};
                        this.scores = body.scores;
                    });
            }
        },
        created() {
            this.setTitle("Daily challenge");
            this.load();
        }
    });
</script>
