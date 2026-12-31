<template id="cup-overlay-view">
    <main class="overlay" v-if="match">
        <p class="overlay-title">{{ match.tournament.name }}, {{ match.round_name }}, best of {{ match.tournament.best_of }}</p>

        <div class="overlay-board">
            <div class="overlay-side is-red" :class="{ 'is-ahead': ahead === 1 }">
                <strong class="overlay-name">{{ name(match.team1) }}</strong>
                <span class="overlay-points" :aria-label="match.score1 + ' points'">{{ match.score1 }}</span>
                <span class="overlay-value" v-if="playing">{{ fmtNumber(match.room.value1) }}</span>
            </div>
            <div class="overlay-side is-blue" :class="{ 'is-ahead': ahead === 2 }">
                <strong class="overlay-name">{{ name(match.team2) }}</strong>
                <span class="overlay-points" :aria-label="match.score2 + ' points'">{{ match.score2 }}</span>
                <span class="overlay-value" v-if="playing">{{ fmtNumber(match.room.value2) }}</span>
            </div>
        </div>

        <p class="overlay-map" v-if="match.winner">{{ name(match.winner === (match.team1 || {}).id ? match.team1 : match.team2) }} wins the match</p>
        <p class="overlay-map" v-else-if="match.room && match.room.map_name">{{ match.room.map_name }}
            <span v-if="match.room.mods">+{{ fmtMods(match.room.mods, 1).join("") }}</span></p>
    </main>
</template>

<script>
    /** A match of a bracket for a stream: a browser source of 1920 x 1080 with nothing behind it. */
    app.component("cup-overlay-view", {
        template: "#cup-overlay-view",
        data: () => ({ match: null, timer: 0 }),
        computed: {
            playing() {
                return !!(this.match && this.match.room && this.match.room.playing);
            },
            ahead() {
                if (!this.playing || this.match.room.value1 === this.match.room.value2) return 0;

                return this.match.room.value1 > this.match.room.value2 ? 1 : 2;
            }
        },
        methods: {
            name(team) {
                return team ? team.name : "Open";
            },
            async load() {
                try {
                    this.match = (await this.api("tournaments/live", { match: Number(window.location.pathname.split("/")[3]) || 0 })).match;
                } catch (e) {
                    // The stream keeps what it has, and the next question may be answered.
                }
                this.timer = window.setTimeout(this.load, this.playing ? 1000 : 3000);
            }
        },
        created() {
            document.documentElement.classList.add("is-overlay");
            this.setTitle("Stream overlay");
            this.load();
        },
        unmounted() {
            window.clearTimeout(this.timer);
            document.documentElement.classList.remove("is-overlay");
        }
    });
</script>
