<template id="changelog-view">
    <div class="page">
        <site-nav></site-nav>
        <page-head title="Changelog" icon="fas fa-code-branch" section="help"></page-head>

        <koneko-slot name="page.top"></koneko-slot>

        <nav class="segments" v-if="tabs.length" aria-label="Versions of">
            <a v-for="tab in tabs" :key="tab.href" :href="tab.href" :aria-current="tab.active ? 'page' : null">{{ tab.label }}</a>
        </nav>

        <section class="card" v-if="loading || failed || !builds.length">
            <load-state :loading="loading" :failed="failed" :empty="!builds.length" :rows="4" @retry="load"
                title="No changes listed yet" text="What is new in each version will be listed here."></load-state>
        </section>

        <template v-else>
            <section class="card build" v-for="build in builds" :key="build.id" :id="build.version">
                <header class="build-head">
                    <h2>{{ build.display_version }}</h2>
                    <span class="badge">{{ build.update_stream.display_name }}</span>
                    <time class="muted">{{ fmtDate(build.created_at) }}</time>
                </header>

                <p class="muted" v-if="!build.changelog_entries.length">No details were written down for this version.</p>

                <div class="build-group" v-for="group in grouped(build)" :key="group.name">
                    <h3>{{ group.name }}</h3>
                    <ul>
                        <li v-for="(entry, index) in group.entries" :key="index" :class="{ 'is-major': entry.major }">
                            <span class="build-kind" :class="'is-' + kindOf(entry)">{{ kindNames[kindOf(entry)] }}</span>
                            <span>{{ entry.title }}</span>
                        </li>
                    </ul>
                </div>
            </section>
        </template>

        <koneko-slot name="page.bottom"></koneko-slot>
        <site-footer></site-footer>
    </div>
</template>

<script>
    app.component("changelog-view", {
        template: "#changelog-view",
        data: () => ({
            loading: true, failed: "", builds: [], streams: [], stream: "",
            kindNames: { add: "New", fix: "Fixed", misc: "Changed" }
        }),
        computed: {
            tabs() {
                if (this.streams.length < 2) return [];

                return [{ label: "All", href: "/changelog", active: !this.stream }].concat(this.streams.map(stream => ({
                    label: stream.display_name, href: "/changelog?stream=" + encodeURIComponent(stream.name),
                    active: this.stream === stream.name
                })));
            }
        },
        methods: {
            kindOf(entry) {
                return this.kindNames[entry.type] ? entry.type : "misc";
            },
            grouped(build) {
                const groups = new Map();

                (build.changelog_entries || []).forEach(entry => {
                    const name = entry.category || "General";

                    if (!groups.has(name)) groups.set(name, []);
                    groups.get(name).push(entry);
                });

                return Array.from(groups, ([name, entries]) => ({ name: name, entries: entries }));
            },
            load() {
                const query = "?limit=50" + (this.stream ? "&stream=" + encodeURIComponent(this.stream) : "");

                return this.loadFast("changelog" + query, () => this.session("GET", "/data/lazer/changelog" + query),
                    body => {
                        this.builds = body.builds || [];
                        this.streams = body.streams || [];
                    });
            }
        },
        created() {
            this.setTitle("Changelog");
            this.stream = new URLSearchParams(window.location.search).get("stream") || "";
            this.load();
        }
    });
</script>
