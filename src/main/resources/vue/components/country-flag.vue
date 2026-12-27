<template id="country-flag">
    <span class="country-tag" v-if="flagClass(code)" :class="flagClass(code)" role="img"
        :aria-label="countryName(code)" :title="countryName(code)"></span>
</template>

<script>
    app.component("country-flag", {
        template: "#country-flag",
        props: { code: { type: String, default: "" } }
    });
</script>
