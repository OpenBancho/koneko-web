<template id="mode-icon">
    <svg class="mode-icon" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
        <circle cx="12" cy="12" r="10" fill="none" stroke="currentColor" stroke-width="2"></circle>
        <path v-if="ruleset === 1" d="M11 6.6a5.5 5.5 0 0 0 0 10.8zM13 6.6a5.5 5.5 0 0 1 0 10.8z"></path>
        <g v-else-if="ruleset === 2"><circle cx="9.2" cy="8.2" r="2"></circle><circle cx="9.2" cy="15.8" r="2"></circle><circle cx="15.8" cy="12" r="2"></circle></g>
        <path v-else-if="ruleset === 3" d="M7 8.2a1 1 0 0 1 2 0v7.6a1 1 0 0 1-2 0zM10.9 6.5a1.1 1.1 0 0 1 2.2 0v11a1.1 1.1 0 0 1-2.2 0zM15 8.2a1 1 0 0 1 2 0v7.6a1 1 0 0 1-2 0z"></path>
        <circle v-else cx="12" cy="12" r="5"></circle>
    </svg>
</template>

<script>
    /** The sign of a game mode. It takes any mode number of the server, relax and autopilot included. */
    app.component("mode-icon", {
        template: "#mode-icon",
        props: { mode: { type: [Number, String], default: 0 } },
        computed: {
            ruleset() {
                const mode = Number(this.mode) || 0;

                return mode === 8 ? 0 : mode % 4;
            }
        }
    });
</script>
