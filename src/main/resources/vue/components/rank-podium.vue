<template id="rank-podium">
    <ol class="podium">
        <li class="podium-place row-link" v-for="(entry, index) in entries" :key="entry.href" :class="'is-' + (index + 1)">
            <span class="podium-medal">{{ index + 1 }}</span>
            <img class="podium-picture" v-if="entry.avatar" :src="entry.avatar" alt="" width="88" height="88">
            <country-flag class="podium-picture" v-else-if="entry.flag" :code="entry.flag"></country-flag>
            <span class="podium-picture podium-tag" v-else>{{ entry.tag }}</span>
            <a class="podium-name row-main" :href="entry.href">{{ entry.name }}</a>
            <span class="podium-sub muted" v-if="entry.country || entry.clan || entry.text">
                <country-flag v-if="entry.country" :code="entry.country"></country-flag>
                <clan-tag :clan="entry.clan"></clan-tag>
                <span v-if="entry.text">{{ entry.text }}</span>
            </span>
            <strong class="podium-value">{{ entry.value }}<span class="unit" v-if="entry.unit">{{ entry.unit }}</span></strong>
        </li>
    </ol>
</template>

<script>
    /** The first three of a ranking. entries: [{ href, name, avatar | flag | tag, country, clan, text, value, unit }] */
    app.component("rank-podium", {
        template: "#rank-podium",
        props: { entries: { type: Array, required: true } }
    });
</script>
