<template id="ranking-head">
    <page-head title="Rankings" icon="fas fa-trophy" :tabs="tabs"></page-head>
</template>

<script>
    /** The tabs of the ranking section. The mode somebody picked stays picked from one ranking to the next. */
    app.component("ranking-head", {
        template: "#ranking-head",
        props: {
            active: { type: String, required: true },
            mode: { type: Number, default: 0 }
        },
        computed: {
            tabs() {
                const suffix = this.mode ? "?mode=" + this.mode : "";
                const tabs = [
                    { id: "players", label: "Players", href: "/leaderboard" + suffix },
                    { id: "countries", label: "Countries", href: "/leaderboard/countries" + suffix },
                    { id: "clans", label: "Clans", href: "/leaderboard/clans" + suffix },
                    { id: "top-plays", label: "Top plays", href: "/leaderboard/top-plays" + suffix }
                ];

                // The daily challenge is played in lazer only.
                if (this.$koneko.lazerEnabled) {
                    tabs.push({ id: "daily", label: "Daily challenge", href: "/leaderboard/daily" });
                }

                return tabs.map(tab => Object.assign(tab, { active: tab.id === this.active }));
            }
        }
    });
</script>
