<template id="cup-view">
    <div class="page">
        <site-nav></site-nav>
        <page-head :title="cup ? cup.name : 'Tournament'" icon="fas fa-trophy" section="beatmaps" :subtitle="subtitle">
            <a class="button button-small" v-if="cup && cup.pool_id" :href="'/tournaments/' + cup.pool_id">Map pool</a>
            <a class="button button-ghost button-small" href="/tournaments">All tournaments</a>
        </page-head>

        <koneko-slot name="page.top"></koneko-slot>

        <section class="card" v-if="loading || failed">
            <load-state :loading="loading" :failed="failed === 'missing' ? '' : failed" :empty="failed === 'missing'" @retry="load"
                title="This tournament does not exist"></load-state>
        </section>

        <template v-else>
            <section class="card" v-if="cup.description || cup.state === 'signup'">
                <p class="comment-text" v-if="cup.description">{{ cup.description }}</p>

                <template v-if="cup.state === 'signup'">
                    <p v-if="cup.team_size > 1" class="muted">The organisers enter the teams.</p>
                    <p v-else-if="!user"><a href="/login">Log in</a> to take part.</p>
                    <button v-else class="button" :class="{ 'button-ghost': mine }" type="button" :disabled="busy" @click="sign">{{ mine ? "Sign off" : "Sign up" }}</button>
                    <p class="error" v-if="error" role="alert">{{ error }}</p>
                </template>
            </section>

            <section class="card" v-if="cup.matches.length">
                <h2>Bracket</h2>
                <tournament-bracket :tournament="cup"></tournament-bracket>
            </section>

            <section class="card">
                <h2>{{ cup.team_size > 1 ? "Teams" : "Players" }} <span class="muted">({{ cup.teams.length }})</span></h2>
                <p class="muted" v-if="!cup.teams.length">Nobody has signed up yet.</p>
                <ol class="cup-teams" v-else>
                    <li v-for="team in cup.teams" :key="team.id">
                        <strong v-if="cup.team_size > 1">{{ team.name }}</strong>
                        <span v-for="player in team.players" :key="player.id"><country-flag :code="player.country"></country-flag>
                            <a :href="'/u/' + player.id">{{ player.name }}</a></span>
                        <span class="muted small" v-if="team.seed">Seed {{ team.seed }}</span>
                    </li>
                </ol>
            </section>
        </template>

        <koneko-slot name="page.bottom"></koneko-slot>
        <site-footer></site-footer>
    </div>
</template>

<script>
    app.component("cup-view", {
        template: "#cup-view",
        data: () => ({ loading: true, failed: "", cup: null, busy: false, error: "", timer: 0 }),
        computed: {
            user() {
                return this.$koneko.user;
            },
            mine() {
                return !!this.user && this.cup.teams.some(team => team.players.some(player => player.id === this.user.id));
            },
            subtitle() {
                if (!this.cup) return "";

                const states = { draft: "Not public yet", signup: "Sign-up is open", running: "Running", finished: "Finished" };

                return [states[this.cup.state], ["osu!", "Taiko", "Catch", "Mania"][this.cup.mode],
                    this.cup.team_size > 1 ? "teams of up to " + this.cup.team_size : "1 against 1", "best of " + this.cup.best_of].join(", ");
            }
        },
        methods: {
            load() {
                const id = Number(window.location.pathname.split("/")[3]) || 0;

                return this.loadFast("cup:" + id, () => this.api("tournaments/tournament", { id: id }), body => {
                    this.cup = body.tournament;
                    this.setTitle(this.cup.name);
                });
            },
            async sign() {
                this.busy = true;
                this.error = "";

                try {
                    await this.session("POST", "/account/tournament", { id: this.cup.id, action: this.mine ? "leave" : "join" });
                    await this.load();
                } catch (e) {
                    this.error = e.message;
                } finally {
                    this.busy = false;
                }
            }
        },
        created() {
            this.setTitle("Tournament");
            this.load();
            // The points of running matches change by themselves.
            this.timer = window.setInterval(() => {
                if (!document.hidden && this.cup && this.cup.state === "running") this.load();
            }, 20000);
        },
        unmounted() {
            window.clearInterval(this.timer);
        }
    });
</script>
