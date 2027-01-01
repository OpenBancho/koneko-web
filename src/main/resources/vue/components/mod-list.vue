<template id="mod-list">
    <span class="mod-list" v-if="mods.length">
        <span class="mod-chip" v-for="mod in mods" :key="mod" :class="'is-' + kind(mod)" :title="name(mod)">{{ mod }}</span>
    </span>
</template>

<script>
    /** The mods of a play, coloured by what they do to it, as in the game. */
    app.component("mod-list", {
        template: "#mod-list",
        props: { mods: { type: Array, default: () => [] } },
        created() {
            this.names = {
                EZ: ["easier", "Easy"], NF: ["easier", "No Fail"], HT: ["easier", "Half Time"], DC: ["easier", "Daycore"],
                HR: ["harder", "Hard Rock"], SD: ["harder", "Sudden Death"], PF: ["harder", "Perfect"], DT: ["harder", "Double Time"],
                NC: ["harder", "Nightcore"], HD: ["harder", "Hidden"], FI: ["harder", "Fade In"], FL: ["harder", "Flashlight"],
                RX: ["automatic", "Relax"], AP: ["automatic", "Autopilot"], AT: ["automatic", "Autoplay"], CN: ["automatic", "Cinema"],
                SO: ["automatic", "Spun Out"], CL: ["system", "Classic"], TD: ["system", "Touch Device"], V2: ["system", "Score V2"],
                MR: ["changed", "Mirror"], RD: ["changed", "Random"], CO: ["changed", "Co-op"], DA: ["changed", "Difficulty Adjust"]
            };
        },
        methods: {
            kind(mod) {
                return (this.names[mod] || ["changed"])[0];
            },
            name(mod) {
                return (this.names[mod] || ["", mod])[1];
            }
        }
    });
</script>
