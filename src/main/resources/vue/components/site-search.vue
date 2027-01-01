<template id="site-search">
    <dialog class="search-window" ref="dialog" aria-label="Search" @close="query = ''" @click.self="close" @keydown="onKey">
        <form class="search-window-field" role="search" @submit.prevent="open">
            <i class="fas fa-search" aria-hidden="true"></i>
            <input ref="input" type="search" v-model="query" @input="suggest" placeholder="Search players, beatmaps and pages"
                aria-label="Search" autocomplete="off" role="combobox" aria-controls="search-window-results"
                :aria-expanded="results.length ? 'true' : 'false'" :aria-activedescendant="results[active] ? 'search-hit-' + active : null">
            <button type="button" @click="close" aria-label="Close"><kbd>Esc</kbd></button>
        </form>

        <div class="search-window-results" id="search-window-results" role="listbox" aria-label="Results">
            <template v-for="(hit, index) in results" :key="hit.href">
                <h3 v-if="hit.group !== (results[index - 1] || {}).group">{{ hit.group }}</h3>
                <a class="search-hit" role="option" :id="'search-hit-' + index" :href="hit.href" tabindex="-1"
                    :aria-selected="index === active ? 'true' : 'false'" :class="{ 'is-active': index === active }"
                    :target="hit.external ? '_blank' : null" :rel="hit.external ? 'noopener' : null"
                    @pointermove="active = index" @click="close">
                    <span class="search-hit-cover" v-if="hit.cover" :style="{ backgroundImage: 'url(' + hit.cover + ')' }"></span>
                    <img v-else-if="hit.avatar" :src="hit.avatar" alt="" width="36" height="36">
                    <span class="search-hit-icon" v-else><i :class="hit.icon" aria-hidden="true"></i></span>
                    <span class="search-hit-text"><strong>{{ hit.title }}</strong><span class="muted" v-if="hit.text">{{ hit.text }}</span></span>
                    <country-flag v-if="hit.country" :code="hit.country"></country-flag>
                    <i class="fas fa-level-down-alt search-hit-enter" v-if="index === active" aria-hidden="true"></i>
                </a>
            </template>

            <p class="search-window-note muted" v-if="busy && !results.length">Searching...</p>
            <p class="search-window-note muted" v-else-if="!results.length">Nothing found for "{{ query.trim() }}"</p>
        </div>
    </dialog>
</template>

<script>
    /** The search of the whole site. Ctrl+K and / open it from everywhere. */
    app.component("site-search", {
        template: "#site-search",
        // The sections of the navigation, which are searched as pages.
        props: { sections: { type: Array, default: () => [] } },
        data: () => ({ query: "", players: [], sets: [], active: 0, busy: false }),
        computed: {
            pages() {
                const query = this.query.trim().toLowerCase();

                return this.sections.flatMap(section => (section.items || [section]).map(item => ({
                    group: "Pages", href: item.href, title: item.label, text: section.items ? section.label : "",
                    icon: item.icon || "fas fa-arrow-right", external: item.external
                }))).filter(page => !query || (page.title + " " + page.text).toLowerCase().includes(query));
            },
            results() {
                if (this.query.trim().length < 2) return this.pages.slice(0, 8);

                return this.players.map(player => ({
                    group: "Players", href: "/u/" + player.id, title: player.name, avatar: this.avatarOf(player.id), country: player.country
                })).concat(this.sets.map(set => ({
                    group: "Beatmaps", href: "/beatmapsets/" + set.set_id, title: set.title,
                    text: set.artist + ", mapped by " + set.creator, cover: this.coverUrl(set.set_id, "list")
                })), this.pages.slice(0, 4));
            }
        },
        methods: {
            show() {
                if (!this.$refs.dialog.open) this.$refs.dialog.showModal();
                this.active = 0;
                this.$refs.input.focus();
            },
            close() {
                if (this.$refs.dialog && this.$refs.dialog.open) this.$refs.dialog.close();
            },
            suggest() {
                const query = this.query.trim();

                this.active = 0;
                clearTimeout(this.typing);

                if (query.length < 2) {
                    this.players = this.sets = [];
                    this.busy = false;
                    return;
                }

                this.busy = true;
                this.typing = setTimeout(async () => {
                    const [players, sets] = await Promise.all([
                        this.linkHidden("/players") ? null : this.apiQuietly("search_players", { q: query, limit: 5 }),
                        this.linkHidden("/beatmaps") ? null : this.apiQuietly("search_beatmapsets", { q: query, limit: 5 })
                    ]);

                    // Somebody who types on does not want the answer to what was there before.
                    if (query !== this.query.trim()) return;

                    this.players = (players && players.results) || [];
                    this.sets = ((sets && sets.beatmapsets) || {}).results || [];
                    this.busy = false;
                }, 180);
            },
            open() {
                const hit = this.$el.querySelector(".search-hit.is-active");

                if (hit) hit.click();
                else if (!this.linkHidden("/players")) window.location.href = "/players?q=" + encodeURIComponent(this.query.trim());
            },
            onKey(event) {
                const step = { ArrowDown: 1, ArrowUp: -1 }[event.key];

                if (!step || !this.results.length) return;

                event.preventDefault();
                this.active = (this.active + step + this.results.length) % this.results.length;
                this.$nextTick(() => {
                    const hit = this.$el.querySelector(".search-hit.is-active");

                    if (hit) hit.scrollIntoView({ block: "nearest" });
                });
            },
            onShortcut(event) {
                const typing = event.target.closest && event.target.closest("input, textarea, select, [contenteditable]");

                if (((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === "k") || (event.key === "/" && !typing)) {
                    event.preventDefault();
                    this.show();
                }
            }
        },
        mounted() {
            document.addEventListener("keydown", this.onShortcut);
        },
        beforeUnmount() {
            clearTimeout(this.typing);
            document.removeEventListener("keydown", this.onShortcut);
        }
    });
</script>
