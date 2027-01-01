<template id="admin-content-view">
    <div class="admin-page">
        <header class="admin-head">
            <h1>Pages and posts</h1>
            <p class="muted">What you write here shows up on the website and in osu!(lazer).</p>
        </header>

        <div class="segments" role="group" aria-label="Kind">
            <button type="button" v-for="entry in kinds" :key="entry.id"
                :class="{ active: kind === entry.id }" :aria-pressed="kind === entry.id ? 'true' : 'false'"
                @click="pick(entry.id)">{{ entry.label }}</button>
        </div>

        <p class="notice" v-if="notice" role="status">{{ notice }}</p>
        <p class="notice notice-error" v-if="error" role="alert">{{ error }}</p>

        <section class="card" v-if="!form">
            <div class="admin-groups-head">
                <h3>{{ current.label }}</h3>
                <button class="button button-small" type="button" @click="open(null)">{{ current.create }}</button>
            </div>

            <load-state :loading="loading" :failed="failed" :empty="!rows.length" :rows="4" @retry="load"
                title="Nothing written yet"></load-state>

            <ul class="plain-list" v-if="!loading && !failed && rows.length">
                <li class="row-link" v-for="row in rows" :key="row.id">
                    <span class="plain-list-text">
                        <a class="row-main" :href="row.href" target="_blank" rel="noopener">{{ row.title }}</a>
                        <span class="muted small">{{ row.detail }}</span>
                    </span>
                    <span class="plain-list-actions">
                        <button class="button button-ghost button-small" type="button" @click="open(row)">Edit</button>
                        <button class="button button-ghost button-small is-danger" type="button" :disabled="busy"
                            v-if="!row.builtIn" @click="remove(row)">Delete</button>
                    </span>
                </li>
            </ul>
        </section>

        <form class="card form-grid" v-else @submit.prevent="save">
            <h3 class="form-wide">{{ existing ? "Edit " + existing.title : current.create }}</h3>

            <template v-if="kind === 'news'">
                <label>Title<input v-model.trim="form.title" required maxlength="200"></label>
                <label>Address
                    <input v-model.trim="form.slug" required maxlength="120" :readonly="!!existing" :placeholder="slugOf(form.title)"
                        @focus="form.slug = form.slug || slugOf(form.title)"></label>
                <label class="form-wide">Short text for the list<input v-model.trim="form.preview" maxlength="300"></label>
                <admin-picture-field class="form-wide" label="Picture at the top (optional)" v-model="form.first_image"
                    :absolute="secure"></admin-picture-field>
                <rich-editor class="form-wide" label="Text" v-model="form.content"></rich-editor>
            </template>

            <template v-if="kind === 'wiki'">
                <label>Title<input v-model.trim="form.title" required maxlength="200"></label>
                <label>Address
                    <input v-model.trim="form.path" required maxlength="180" :readonly="!!existing" placeholder="Rules/Chat"
                        @focus="form.path = form.path || slugOf(form.title)"></label>
                <rich-editor class="form-wide" label="Text" v-model="form.markdown"></rich-editor>
            </template>

            <template v-if="kind === 'changelog'">
                <label>Version<input v-model.trim="form.version" required maxlength="60" :readonly="!!existing"></label>
                <label>Stream<input v-model.trim="form.stream" required maxlength="30" :readonly="!!existing"></label>

                <fieldset class="form-wide entry-editor">
                    <legend>Changes</legend>
                    <div class="entry-row" v-for="(entry, index) in form.entries" :key="index">
                        <select-box><select v-model="entry.type" aria-label="Kind of change">
                            <option value="add">New</option><option value="fix">Fixed</option><option value="misc">Changed</option>
                        </select></select-box>
                        <input v-model.trim="entry.category" placeholder="Category" aria-label="Category" maxlength="60">
                        <input v-model.trim="entry.title" placeholder="What changed" aria-label="What changed" required maxlength="300">
                        <label class="form-check"><input type="checkbox" v-model="entry.major"> Important</label>
                        <button class="button button-ghost button-small" type="button" @click="form.entries.splice(index, 1)">Remove</button>
                    </div>
                    <button class="button button-ghost button-small" type="button" @click="addEntry">Add a change</button>
                </fieldset>
            </template>

            <template v-if="kind === 'packs'">
                <label>Name<input v-model.trim="form.name" required maxlength="200"></label>
                <label>Tag<input v-model.trim="form.tag" required maxlength="60" :readonly="!!existing" placeholder="S1"></label>
                <label>Kind
                    <select-box><select v-model="form.type">
                        <option v-for="(label, id) in packTypes" :key="id" :value="id">{{ label }}</option>
                    </select></select-box></label>
                <template v-if="form.type === 'chart'">
                    <label>First day<input v-model="form.starts_at" type="date" required></label>
                    <label>Last day<input v-model="form.ends_at" type="date" required :min="form.starts_at"></label>
                    <p class="muted small form-wide">Players are ranked by what they play on these maps from the first to the last day. The game
                        shows it under Rankings, Spotlights.</p>
                </template>
                <label>Download address (optional)<input v-model.trim="form.url" type="url" maxlength="300"></label>
                <label class="form-wide">Beatmap set numbers, separated by spaces
                    <textarea v-model="form.sets" rows="3" required placeholder="1 41823 39804"></textarea></label>
            </template>

            <div class="form-wide form-actions">
                <button class="button" type="submit" :disabled="busy">Save</button>
                <button class="button button-ghost" type="button" @click="leave() && close()">Cancel</button>
            </div>
        </form>
    </div>
</template>

<script>
    /** Writes the documents of the site: news, wiki pages, the changelog and beatmap packs. */
    app.component("admin-content-view", {
        template: "#admin-content-view",
        data: () => ({
            loading: true, failed: "", busy: false, notice: "", error: "",
            kind: "news", rows: [], form: null, existing: null, opened: "",
            // The game needs whole addresses, and shows only pictures that come over https.
            secure: window.location.protocol === "https:",
            kinds: [
                { id: "news", label: "News", create: "Write a post" },
                { id: "wiki", label: "Wiki", create: "Write a page" },
                { id: "changelog", label: "Changelog", create: "Add a version" },
                { id: "packs", label: "Beatmap packs", create: "Create a pack" }
            ],
            packTypes: {
                standard: "Standard", featured_artist: "Featured artist", tournament: "Tournament", loved: "Loved",
                chart: "Chart", theme: "Theme", artist: "Artist"
            }
        }),
        computed: {
            current() {
                return this.kinds.find(entry => entry.id === this.kind);
            },
            // The Markdown in the form, or null for the kinds that have none.
            text() {
                if (!this.form) return null;

                return { news: this.form.content, wiki: this.form.markdown }[this.kind] ?? null;
            }
        },
        methods: {
            slugOf(title) {
                return String(title || "").normalize("NFKD").replace(/[^\w]+/g, "-").replace(/^-+|-+$/g, "")
                    .toLowerCase().slice(0, 100);
            },
            pick(kind) {
                if (!this.leave()) return;

                this.kind = kind;
                this.notice = "";
                this.close();
                this.load();
            },
            async load() {
                const kind = this.kind;

                this.loading = true;
                this.failed = "";
                this.rows = [];

                try {
                    // no-store: the list has to show what was saved a second ago.
                    const response = await fetch("/data/lazer/" + kind + "?limit=50", { cache: "no-store" });

                    if (!response.ok) throw new Error("status " + response.status);

                    const body = await response.json();

                    if (kind === this.kind) this.rows = this.rowsOf(body);
                } catch (e) {
                    if (kind === this.kind) this.failed = "unreachable";
                } finally {
                    if (kind === this.kind) this.loading = false;
                }
            },
            rowsOf(body) {
                const address = value => value.split("/").map(encodeURIComponent).join("/");

                if (this.kind === "news") {
                    return (body.news_posts || []).map(post => ({
                        id: post.slug, title: post.title, detail: this.fmtDate(post.published_at) + " by " + post.author,
                        href: "/news/" + address(post.slug)
                    }));
                }

                if (this.kind === "wiki") {
                    return body.map(page => ({
                        id: page.path, title: page.title,
                        detail: page.path + (page.built_in ? " (built in, saving it makes it yours)" : ""),
                        builtIn: !!page.built_in, href: "/wiki/" + address(page.path)
                    }));
                }

                if (this.kind === "changelog") {
                    return (body.builds || []).map(build => ({
                        id: build.update_stream.name + "/" + build.version, title: build.version,
                        detail: build.update_stream.name + ", " + this.fmtDate(build.created_at),
                        href: "/changelog#" + encodeURIComponent(build.version)
                    }));
                }

                return (body.beatmap_packs || []).map(pack => ({
                    id: pack.tag, title: pack.name, detail: pack.tag, href: "/packs/" + address(pack.tag)
                }));
            },
            async open(row) {
                this.notice = "";
                this.error = "";

                try {
                    const item = row
                        ? await this.session("GET", "/admin/api/content/" + this.kind + "/item?id=" + encodeURIComponent(row.id))
                        : {};

                    this.form = this.formOf(item);
                    this.opened = JSON.stringify(this.form);
                    this.existing = row;
                } catch (e) {
                    this.error = e.message;
                }
            },
            formOf(item) {
                if (this.kind === "news") {
                    return {
                        slug: item.slug || "", title: item.title || "", preview: item.preview || "",
                        first_image: item.first_image || "", content: item.content || "", author: item.author || ""
                    };
                }

                if (this.kind === "wiki") {
                    return { path: item.path || "", title: item.title || "", markdown: item.markdown || "" };
                }

                if (this.kind === "changelog") {
                    return {
                        version: item.version || "", stream: item.update_stream ? item.update_stream.name : "stable",
                        entries: (item.changelog_entries || [{ type: "add", category: "", title: "", major: false }])
                            .map(entry => Object.assign({}, entry))
                    };
                }

                return {
                    tag: item.tag || "", name: item.name || "", type: item.type || "standard", url: item.url || "",
                    starts_at: item.starts_at || "", ends_at: item.ends_at || "",
                    author: item.author || "", sets: (item.beatmapset_ids || []).join(" "),
                    // Not in the form, but a save replaces the whole pack.
                    ruleset_id: item.ruleset_id ?? null, no_diff_reduction: !!item.no_diff_reduction
                };
            },
            addEntry() {
                const last = this.form.entries[this.form.entries.length - 1];

                this.form.entries.push({ type: "add", category: last ? last.category : "", title: "", major: false });
            },
            close() {
                this.form = null;
                this.existing = null;
                this.error = "";
            },
            unsaved() {
                return !!this.form && JSON.stringify(this.form) !== this.opened;
            },
            /** Whether the form may go away. Asks when something in it would be lost. */
            leave() {
                return !this.unsaved() || window.confirm("Your changes are not saved. Leave them behind?");
            },
            /** Before the panel or the browser follows a link away from the form. */
            onClick(event) {
                const link = event.target.closest && event.target.closest("a[href]");

                if (!link || link.target === "_blank" || link.closest(".rich-page") || this.leave()) return;

                event.preventDefault();
                event.stopPropagation();
            },
            onUnload(event) {
                if (this.unsaved()) event.preventDefault();
            },
            async run(work) {
                this.busy = true;
                this.error = "";

                try {
                    await work();
                } catch (e) {
                    this.error = e.message;
                } finally {
                    this.busy = false;
                }
            },
            save() {
                if (this.text !== null && !this.text.trim()) {
                    this.error = "Write a text first.";
                    return;
                }

                const body = Object.assign({}, this.form);

                if (this.kind === "packs") {
                    body.beatmapset_ids = (body.sets.match(/\d+/g) || []).map(Number);
                    delete body.sets;
                }

                // An empty picture means none, not a picture without an address.
                if (this.kind === "news" && !body.first_image) body.first_image = null;

                return this.run(async () => {
                    await this.session("POST", "/admin/api/content/" + this.kind + "/save", body);
                    this.close();
                    this.notice = "Saved. The page shows it within half a minute.";
                    await this.load();
                });
            },
            async remove(row) {
                if (!await this.ask({ title: "Delete \"" + row.title + "\"?", text: "This cannot be undone.", confirm: "Delete", danger: true })) return;

                return this.run(async () => {
                    await this.session("POST", "/admin/api/content/" + this.kind + "/remove", { id: row.id });
                    this.notice = "Deleted.";
                    await this.load();
                });
            }
        },
        created() {
            this.setTitle("Pages and posts");
            this.load();
        },
        mounted() {
            document.addEventListener("click", this.onClick, true);
            window.addEventListener("beforeunload", this.onUnload);
        },
        unmounted() {
            document.removeEventListener("click", this.onClick, true);
            window.removeEventListener("beforeunload", this.onUnload);
        }
    });
</script>
