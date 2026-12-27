<template id="clan-tag">
    <a class="clan-tag" v-if="clan" :href="'/clans/' + clan.id" :title="clan.name">{{ clan.tag }}</a>
</template>

<script>
    app.component("clan-tag", {
        template: "#clan-tag",
        props: { clan: { type: Object, default: null } }
    });
</script>
