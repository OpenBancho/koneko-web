<template id="tournament-bracket">
    <div class="bracket" tabindex="0" role="group" aria-label="Bracket">
        <section class="bracket-round" v-for="round in rounds" :key="round.number">
            <h3>{{ round.name }}</h3>

            <div class="bracket-matches">
                <article class="bracket-match" v-for="match in round.matches" :key="match.id" :class="{ 'is-live': match.live }">
                    <p class="bracket-team" v-for="side in sides(match)" :key="side.key" :class="{ 'is-winner': side.won, muted: !side.team || side.lost }">
                        <span>{{ side.team ? side.team.name : side.nobody }}</span>
                        <strong v-if="match.team1 && match.team2">{{ side.score }}</strong>
                    </p>
                    <p class="bracket-info muted">
                        <span v-if="match.live"><i class="fas fa-circle" aria-hidden="true"></i> Live</span>
                        <time v-else-if="match.starts_at && !match.winner">{{ fmtDateTime(match.starts_at * 1000) }}</time>
                        <a v-if="match.match_id" :href="'/matches/' + match.match_id">Scores</a>
                        <slot :match="match"></slot>
                    </p>
                </article>
            </div>
        </section>
    </div>
</template>

<script>
    /** The matches of a tournament, round by round. What stands in the slot is shown under each match. */
    app.component("tournament-bracket", {
        template: "#tournament-bracket",
        props: { tournament: { type: Object, required: true } },
        computed: {
            rounds() {
                const rounds = [];

                this.tournament.matches.forEach(match => {
                    if (!rounds.length || rounds[rounds.length - 1].number !== match.round) {
                        rounds.push({ number: match.round, name: match.round_name, matches: [] });
                    }
                    rounds[rounds.length - 1].matches.push(match);
                });

                return rounds;
            }
        },
        methods: {
            sides(match) {
                return [1, 2].map(key => {
                    const id = match["team" + key];

                    return {
                        key: key, team: this.tournament.teams.find(team => team.id === id), score: match["score" + key],
                        won: !!id && match.winner === id, lost: !!match.winner && match.winner !== id,
                        nobody: match.round === 1 ? "No opponent" : "Open"
                    };
                });
            }
        }
    });
</script>
