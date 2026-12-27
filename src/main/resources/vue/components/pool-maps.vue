<template id="pool-maps">
    <ul class="set-list">
        <li class="set-row row-link" v-for="map in maps" :key="map.pick">
            <span class="play-cover" :style="map.beatmap ? { backgroundImage: 'url(&quot;' + coverUrl(map.beatmap.set_id, 'list') + '&quot;)' } : null" aria-hidden="true"></span>
            <span class="pack-tag pool-pick">{{ map.pick }}</span>
            <span class="play-main" v-if="map.beatmap">
                <a class="play-title row-main" :href="'/beatmaps/' + map.map_id">{{ map.beatmap.title }} <span class="muted">by {{ map.beatmap.artist }}</span></a>
                <span class="play-sub pool-sub muted">{{ map.beatmap.version }}, mapped by {{ map.beatmap.creator }}</span>
            </span>
            <span class="play-main" v-else>
                <a class="play-title row-main" :href="'/beatmaps/' + map.map_id">Beatmap {{ map.map_id }}</a>
            </span>
            <span class="pool-facts muted" v-if="map.beatmap">
                <span class="star-dot" :style="{ background: starColor(map.beatmap.diff) }" aria-hidden="true"></span>
                {{ fmtDecimal(map.beatmap.diff) }}&#9733; &middot; {{ fmtLength(map.beatmap.total_length) }} &middot; {{ Math.round(map.beatmap.bpm) }} BPM
            </span>
            <slot :map="map"></slot>
        </li>
    </ul>
</template>

<script>
    /** The beatmaps of a map pool, each with its pick; the slot is for what staff can do with one. */
    app.component("pool-maps", {
        template: "#pool-maps",
        props: { maps: { type: Array, required: true } }
    });
</script>
