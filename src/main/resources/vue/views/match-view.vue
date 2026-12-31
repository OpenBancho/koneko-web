<template id="match-view">
    <div class="page">
        <site-nav></site-nav>
        <page-head :title="match ? match.name : 'Match'" icon="fas fa-users" section="community" :subtitle="subtitle">
            <a class="button button-ghost button-small" href="/matches">All matches</a>
        </page-head>

        <koneko-slot name="page.top"></koneko-slot>

        <section class="card" v-if="loading || failed || !games.length">
            <load-state :loading="loading" :failed="failed === 'missing' ? '' : failed" :empty="!games.length || !!failed" @retry="load"
                :title="failed === 'missing' ? 'This match does not exist' : 'Nothing was played in this match'"></load-state>
        </section>

        <template v-else>
            <section class="card match-game" v-for="game in games" :key="game.id">
                <header class="match-game-head">
                    <h2><a v-if="game.map_id > 0" :href="'/b/' + game.map_id">{{ game.map_name || "Beatmap " + game.map_id }}</a>
                        <template v-else>{{ game.map_name || "Unknown beatmap" }}</template></h2>
                    <time class="muted small" :title="fmtDateTime(game.ended_at * 1000)">{{ fmtDate(game.ended_at * 1000) }}</time>
                </header>

                <p class="match-teams" v-if="teams(game)">
                    <strong class="match-red">Red {{ fmtNumber(teams(game).red) }}</strong>
                    <strong class="match-blue">Blue {{ fmtNumber(teams(game).blue) }}</strong>
                </p>

                <p class="muted" v-if="!game.scores.length">No scores were kept.</p>

                <div class="table-scroll" v-else>
                    <table class="match-scores">
                        <thead><tr><th>#</th><th>Player</th><th>Score</th><th>Combo</th><th>300 / 100 / 50 / miss</th><th>Mods</th></tr></thead>
                        <tbody>
                            <tr v-for="(score, index) in game.scores" :key="score.player.id" :class="{ 'match-failed': !score.passed }">
                                <td>{{ index + 1 }}</td>
                                <td><span class="match-team" v-if="versus(game)" :class="score.team === 2 ? 'match-red' : 'match-blue'"
                                        :title="score.team === 2 ? 'Red' : 'Blue'"><i class="fas fa-circle" aria-hidden="true"></i></span>
                                    <country-flag :code="score.player.country"></country-flag>
                                    <a :href="'/u/' + score.player.id">{{ score.player.name }}</a>
                                    <span class="muted small" v-if="!score.passed"> failed</span></td>
                                <td>{{ fmtNumber(score.score) }}</td>
                                <td>{{ fmtNumber(score.max_combo) }}x</td>
                                <td>{{ score.n300 }} / {{ score.n100 }} / {{ score.n50 }} / {{ score.nmiss }}</td>
                                <td>{{ (score.lazer_mods || fmtMods(score.mods, 1)).join(" ") }}</td>
                            </tr>
                        </tbody>
                    </table>
                </div>
            </section>
        </template>

        <koneko-slot name="page.bottom"></koneko-slot>
        <site-footer></site-footer>
    </div>
</template>

<script>
    app.component("match-view", {
        template: "#match-view",
        data: () => ({ loading: true, failed: "", match: null }),
        computed: {
            games() {
                return (this.match && this.match.games) || [];
            },
            subtitle() {
                if (!this.match) return "";

                const points = (this.match.points || []).map(one => this.sideName(one.side) + " " + one.points).join(", ");

                return (this.match.lazer ? "osu!lazer, " : "osu!stable, ") + this.fmtDateTime(this.match.created_at * 1000)
                    + (this.match.best_of ? ", best of " + this.match.best_of + (points ? ": " + points : "") : "");
            }
        },
        methods: {
            versus(game) {
                return game.team_type >= 2;
            },
            /** The points of both sides; failed plays do not count. */
            teams(game) {
                if (!this.versus(game)) return null;

                const sum = team => game.scores.filter(score => score.team === team && score.passed)
                    .reduce((all, score) => all + score.score, 0);

                return { red: sum(2), blue: sum(1) };
            },
            sideName(side) {
                if (typeof side === "string") return side;

                for (const game of this.games) {
                    const score = game.scores.find(one => one.player.id === side);

                    if (score) return score.player.name;
                }

                return "Player " + side;
            },
            load() {
                const id = Number(window.location.pathname.split("/")[2]) || 0;

                return this.loadFast("match:" + id, () => this.api("get_match", { id: id }), body => {
                    this.match = body.match;
                    this.setTitle(body.match.name);
                });
            }
        },
        created() {
            this.setTitle("Match");
            this.load();
        }
    });
</script>
