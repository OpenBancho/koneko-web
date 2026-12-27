<template id="page-pager">
    <nav class="pager" v-if="total > limit || offset > 0" aria-label="Pages">
        <button class="button button-ghost button-small" type="button" :disabled="offset === 0"
            @click="go(offset - limit)">Previous</button>

        <button class="pager-page" type="button" v-for="(page, index) in pages" :key="index"
            :disabled="page === null" :class="{ active: page === current }"
            :aria-current="page === current ? 'page' : null"
            @click="go((page - 1) * limit)">{{ page === null ? "&hellip;" : page }}</button>

        <button class="button button-ghost button-small" type="button" :disabled="offset + limit >= total"
            @click="go(offset + limit)">Next</button>
    </nav>
</template>

<script>
    app.component("page-pager", {
        template: "#page-pager",
        props: {
            offset: { type: Number, required: true },
            limit: { type: Number, required: true },
            total: { type: Number, required: true },
            /** For a list in the middle of a page: do not jump to the top. */
            stay: { type: Boolean, default: false }
        },
        emits: ["go"],
        computed: {
            current() {
                return Math.floor(this.offset / this.limit) + 1;
            },
            // The first, the last and the ones around the current page; null stands for a gap.
            pages() {
                const last = Math.max(1, Math.ceil(this.total / this.limit));
                const pages = [];

                for (let page = 1; page <= last; page++) {
                    if (page === 1 || page === last || Math.abs(page - this.current) <= 1) {
                        pages.push(page);
                    } else if (pages[pages.length - 1] !== null) {
                        pages.push(null);
                    }
                }

                return pages;
            }
        },
        methods: {
            go(offset) {
                this.$emit("go", Math.max(0, offset));

                if (this.stay) return;

                const still = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
                window.scrollTo({ top: 0, behavior: still ? "auto" : "smooth" });
            }
        }
    });
</script>
