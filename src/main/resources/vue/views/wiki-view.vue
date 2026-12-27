<template id="wiki-view">
    <div class="page">
        <site-nav></site-nav>
        <page-head title="Help" icon="fas fa-life-ring" section="help"></page-head>

        <koneko-slot name="page.top"></koneko-slot>

        <div class="wiki">
            <nav class="card wiki-side" v-if="pages.length" aria-label="Wiki pages">
                <template v-for="group in groups" :key="group.name">
                    <h2 v-if="group.name">{{ group.name }}</h2>
                    <a v-for="entry in group.pages" :key="entry.path" :href="'/wiki/' + entry.path"
                        :aria-current="entry.path === path ? 'page' : null">{{ entry.title }}</a>
                </template>
            </nav>

            <section class="card wiki-main">
                <load-state v-if="loading || failed || (!path && !pages.length)" :loading="loading"
                    :failed="failed === 'missing' ? '' : failed" empty :rows="5" @retry="load"
                    :title="path ? 'This page does not exist' : 'The wiki is still empty'"
                    :text="path ? 'Nobody has written it yet.' : 'Staff can write guides and rules here.'"></load-state>

                <template v-else-if="path && document">
                    <!-- The game wants the title in the text itself, so most pages bring their own. -->
                    <h1 v-if="!document.html.startsWith('<h1')">{{ document.title }}</h1>
                    <!-- Rendered from Markdown on the server, which escapes everything that is not Markdown. -->
                    <div class="doc-body" v-html="document.html"></div>
                </template>

                <div class="empty-state" v-else>
                    <h2>Pick a page</h2>
                    <p>{{ pages.length }} {{ pages.length === 1 ? "page has" : "pages have" }} been written so far.</p>
                </div>
            </section>
        </div>

        <koneko-slot name="page.bottom"></koneko-slot>
        <site-footer></site-footer>
    </div>
</template>

<script>
    app.component("wiki-view", {
        template: "#wiki-view",
        data: () => ({ loading: true, failed: "", path: "", pages: [], document: null }),
        computed: {
            // "Rules/Chat" is listed under "Rules"; pages without a folder come first.
            groups() {
                const groups = new Map([["", []]]);

                this.pages.forEach(entry => {
                    const parts = entry.path.split("/");
                    const name = parts.length > 1 ? parts[0].replace(/_/g, " ") : "";

                    if (!groups.has(name)) groups.set(name, []);
                    groups.get(name).push(entry);
                });

                return Array.from(groups, ([name, pages]) => ({ name: name, pages: pages }))
                    .filter(group => group.pages.length);
            }
        },
        methods: {
            load() {
                const path = window.location.pathname.replace(/^\/wiki\/?/, "").replace(/\/$/, "");

                this.path = decodeURIComponent(path);

                return this.loadFast("wiki:" + path, async () => {
                    const list = this.session("GET", "/data/lazer/wiki").catch(e => {
                        if (path) return [];
                        throw e;
                    });
                    const document = path ? this.session("GET", "/data/lazer/wiki/" + path) : null;

                    // The list is shown next to a missing page as well.
                    this.pages = await list;

                    return { pages: this.pages, document: await document };
                }, body => {
                    this.pages = body.pages;
                    this.document = body.document;
                    this.setTitle(body.document ? body.document.title : "Wiki");
                });
            }
        },
        created() {
            this.setTitle("Wiki");
            this.load();
        }
    });
</script>
