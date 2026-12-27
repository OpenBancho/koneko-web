<template id="load-state">
    <div class="skeleton-rows" v-if="loading" aria-busy="true" aria-label="Loading">
        <div class="skeleton skeleton-row" v-for="n in rows" :key="n"></div>
    </div>

    <div class="empty-state" v-else-if="failed || empty">
        <h2>{{ failed ? "This list could not be loaded" : title }}</h2>
        <p>{{ failed ? "The game server did not answer. Try again in a moment." : text }}</p>
        <button class="button button-ghost button-small" type="button" v-if="failed"
            @click="$emit('retry')">Try again</button>
        <slot v-else></slot>
    </div>
</template>

<script>
    /** What stands in for a list while it loads, when it failed, and when there is nothing in it. */
    app.component("load-state", {
        template: "#load-state",
        props: {
            loading: { type: Boolean, default: false },
            failed: { type: String, default: "" },
            empty: { type: Boolean, default: false },
            title: { type: String, default: "Nothing here yet" },
            text: { type: String, default: "" },
            rows: { type: Number, default: 8 }
        },
        emits: ["retry"]
    });
</script>
