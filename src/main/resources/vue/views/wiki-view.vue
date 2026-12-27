<template id="wiki-view">
    <div class="page">
        <site-nav></site-nav>
        <page-head title="Help" icon="fas fa-life-ring" section="help"></page-head>

        <koneko-slot name="page.top"></koneko-slot>

        <div class="wiki">
            <nav class="card wiki-side" v-if="pages.length && (path || document)" aria-label="Wiki pages">
                <template v-for="group in groups" :key="group.name">
                    <h2 v-if="group.name && !group.titled">{{ group.name }}</h2>
                    <a v-for="entry in group.pages" :key="entry.path" :href="'/wiki/' + entry.path"
                        :aria-current="entry.path === path ? 'page' : null">{{ entry.title }}</a>
                </template>
            </nav>

            <section class="card wiki-main">
                <load-state v-if="loading || failed || (!path && !pages.length)" :loading="loading"
                    :failed="failed === 'missing' ? '' : failed" empty :rows="5" @retry="load"
                    :title="path ? 'This page does not exist' : 'The wiki is still empty'"
                    :text="path ? 'Nobody has written it yet.' : 'Staff can write guides and rules here.'"></load-state>

                <template v-else-if="document">
                    <!-- The game wants the title in the text itself, so most pages bring their own. -->
                    <h1 v-if="!document.html.startsWith('<h1')">{{ document.title }}</h1>
                    <!-- Rendered from Markdown on the server, which escapes everything that is not Markdown. -->
                    <div class="doc-body" v-html="document.html"></div>
                </template>

                <!-- Without a main page the start shows every page there is. -->
                <div class="wiki-index" v-else>
                    <div v-for="group in groups" :key="group.name">
                        <h2>{{ group.name || "Pages" }}</h2>
                        <a v-for="entry in group.pages" :key="entry.path" :href="'/wiki/' + entry.path">{{ entry.title }}</a>
                    </div>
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

                // A page "Rules" next to a folder "Rules" opens that folder instead of standing in front of it.
                groups.set("", groups.get("").filter(entry => {
                    const folder = groups.get(entry.path.replace(/_/g, " "));

                    if (folder) folder.unshift(entry);
                    return !folder;
                }));

                return Array.from(groups, ([name, pages]) => ({
                    name: name, pages: pages, titled: pages.some(entry => entry.path.replace(/_/g, " ") === name)
                })).filter(group => group.pages.length);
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

                    const main = path ? null : this.pages.find(entry => /^main([_ ]page)?$/i.test(entry.path));

                    return {
                        pages: this.pages,
                        document: await (main ? this.session("GET", "/data/lazer/wiki/" + main.path) : document)
                    };
                }, body => {
                    this.pages = body.pages;
                    this.document = body.document;
                    this.setTitle(path && body.document ? body.document.title : "Wiki");
                });
            }
        },
        created() {
            this.setTitle("Wiki");
            this.load();
        }
    });
</script>
