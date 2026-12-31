<template id="page-head">
    <header class="page-head">
        <div class="page-head-row">
            <span class="page-head-icon" v-if="icon" aria-hidden="true"><i :class="icon"></i></span>

            <div class="page-head-text">
                <h1>{{ title }}</h1>
                <p v-if="subtitle">{{ subtitle }}</p>
            </div>

            <div class="page-head-actions"><slot></slot></div>
        </div>

        <nav class="page-tabs" ref="tabs" v-if="shownTabs.length" :aria-label="title">
            <a v-for="tab in shownTabs" :key="tab.href" :href="tab.href"
                :aria-current="tab.active ? 'page' : null">{{ tab.label }}</a>
        </nav>

        <nav class="page-filters facet-options" v-if="filters.length" :aria-label="title + ', filter'">
            <a class="facet-option" v-for="filter in filters" :key="filter.href" :href="filter.href" :class="{ active: filter.active }"
                :aria-current="filter.active ? 'page' : null">{{ filter.label }}</a>
        </nav>
    </header>
</template>

<script>
    /** The strip every section of the site opens with: what this is, and the pages next to it. */
    app.component("page-head", {
        template: "#page-head",
        props: {
            title: { type: String, required: true },
            subtitle: { type: String, default: "" },
            icon: { type: String, default: "" },
            // [{ label, href, active }]
            tabs: { type: Array, default: () => [] },
            // Without tabs of its own a page shows the pages next to it: beatmaps, community or help.
            section: { type: String, default: "" },
            // What this page can be narrowed down to, in the same form as the tabs. The tabs stay above it.
            filters: { type: Array, default: () => [] }
        },
        computed: {
            shownTabs() {
                if (this.tabs.length || !this.section) return this.tabs;

                const lazer = this.$koneko.lazerEnabled;
                const pages = {
                    beatmaps: [["Listing", "/beatmaps"], ["Packs", lazer && "/packs"], ["Tournaments", "/tournaments"]],
                    community: [["Players", "/players"], ["Matches", "/matches"], ["News", lazer && "/news"]],
                    help: [["How to connect", "/connect"], ["Wiki", lazer && "/wiki"], ["Changelog", lazer && "/changelog"],
                        ["Account restrictions", "/restrictions"]]
                }[this.section].filter(([, href]) => href);
                const path = window.location.pathname;

                return pages.length < 2 ? [] : pages.map(([label, href]) => (
                    { label, href, active: path === href || path.startsWith(href + "/")
                        || href === "/beatmaps" && path.startsWith("/beatmapsets/") }));
            }
        },
        watch: {
            // A phone does not show every tab at once.
            shownTabs: {
                immediate: true,
                handler() {
                    this.$nextTick(() => {
                        const row = this.$refs.tabs;

                        this.centreTab(row, row && row.querySelector('[aria-current="page"]'));
                    });
                }
            }
        }
    });
</script>
