<template id="admin-marketplace-view">
    <div class="admin-page">
        <header class="admin-head">
            <h1>Marketplace</h1>
            <p class="muted">
                One plugin works on the website, on bancho.jar and on lazer.jar, and starts when the servers restart.
                Themes need no restart.
            </p>
        </header>

        <section class="card" v-if="view || pending || error">
            <div class="admin-theme-alert is-warning" v-if="pending" role="status">
                <span>Restart {{ pending }} to finish the changes.</span>
            </div>
            <div class="admin-theme-alert is-error" v-if="error && !item" role="alert">
                <span>{{ error }}</span>
            </div>
            <div class="admin-theme-alert is-warning" v-if="view && view.error" role="alert">
                <span>{{ view.error }}</span>
            </div>
            <div class="admin-theme-alert is-warning" v-if="view && view.keyError" role="alert">
                <span>{{ view.keyError }}</span>
            </div>
            <div class="admin-theme-alert is-warning" v-if="view && !view.available" role="status">
                <span>Downloads are turned off. Remove MARKETPLACE_URL=off from .env to turn them on.</span>
            </div>

            <div class="market-bar" v-if="view">
                <div class="market-tabs" role="group" aria-label="What to show">
                    <button class="market-tab" type="button" v-for="entry in tabs" :key="entry.id" :aria-pressed="tab === entry.id"
                        @click="tab = entry.id">{{ entry.label }} <span class="market-count">{{ entry.items.length }}</span></button>
                </div>

                <div class="market-tools" v-if="view.available">
                    <button class="button button-ghost button-small" type="button" :disabled="!!busy" @click="load(true)">
                        {{ loading ? "Checking\u2026" : "Check for updates" }}
                    </button>
                    <button class="button button-ghost button-small" type="button" :disabled="!!busy" @click="askKey">
                        {{ view.hasKey ? "Change access key" : "Enter access key" }}
                    </button>
                </div>
            </div>
        </section>

        <div class="skeleton-rows" v-if="loading && !view">
            <div class="skeleton skeleton-row" v-for="n in 4" :key="n"></div>
        </div>

        <template v-if="view">
            <section class="card" v-if="!shown.length">
                <p class="muted">{{ tab === "installed" ? "Nothing is installed yet." : "There is nothing here right now." }}</p>
            </section>

            <ul class="market-grid" v-else>
                <li class="market-card" v-for="entry in shown" :key="entry.key">
                    <button class="market-open" type="button" :aria-label="'Show ' + entry.name" @click="show(entry)">
                        <market-picture :src="entry.images[0]" :name="entry.name" :colours="entry.css_variables"></market-picture>
                    </button>

                    <div class="market-body">
                        <h3 class="market-name">{{ entry.name }}</h3>
                        <p class="muted small">
                            {{ entry.kind === "theme" ? "Theme" : "Plugin" }}{{ entry.author ? " by " + entry.author : "" }}
                            <template v-if="typeof entry.downloads === 'number'">&middot; {{ downloadsOf(entry) }}</template>
                        </p>
                        <p class="small market-summary" v-if="entry.description">{{ entry.description }}</p>
                    </div>

                    <div class="market-foot">
                        <button class="button button-small" type="button" v-if="next(entry)" :disabled="!!busy || !fits(entry)"
                            @click="next(entry).run()">{{ busy === entry.key ? "Working\u2026" : next(entry).label }}</button>
                        <span class="admin-badge" v-for="badge in badges(entry)" :key="badge.text" :class="badge.tone">{{ badge.text }}</span>
                    </div>
                </li>
            </ul>
        </template>

        <dialog class="admin-dialog market-detail" ref="detail" :aria-label="item ? item.name : ''" @close.self="closed" @click.self="hide">
            <div class="market-detail-grid" v-if="item">
                <div class="market-gallery">
                    <button class="market-open" type="button" v-if="item.images.length" aria-label="Enlarge this picture"
                        @click="enlarged = true">
                        <market-picture :src="item.images[picture]" :name="item.name" :colours="item.css_variables"></market-picture>
                    </button>
                    <market-picture v-else :name="item.name" :alt="item.name" :colours="item.css_variables"></market-picture>

                    <div class="market-thumbs" v-if="item.images.length > 1">
                        <button class="market-thumb" type="button" v-for="(image, index) in item.images" :key="image"
                            :aria-label="'Picture ' + (index + 1)" :aria-pressed="picture === index" @click="picture = index">
                            <img :src="image" alt="" loading="lazy">
                        </button>
                    </div>
                </div>

                <div class="market-about">
                    <h2 class="market-name">{{ item.name }}</h2>
                    <p class="muted small">
                        <template v-if="item.author">By {{ item.author }}. </template>
                        <template v-if="item.installed">Version {{ item.installed }} is installed. </template>
                        <template v-if="item.version && item.version !== item.installed">Version {{ item.version }} is available. </template>
                        <template v-if="!item.version">Not offered by the marketplace right now. </template>
                        <template v-if="typeof item.downloads === 'number'">{{ downloadsOf(item) }}. </template>
                    </p>

                    <p v-if="item.description">{{ item.description }}</p>
                    <p class="market-details small" v-if="item.details">{{ item.details }}</p>
                    <p class="muted small" v-if="item.free">
                        Free under the AGPL-3.0. <a v-if="item.source" :href="item.source" download>Download the source code</a>
                    </p>

                    <p class="admin-badges" v-if="item.servers && Object.keys(item.servers).length">
                        <span class="admin-badge" v-for="(state, server) in item.servers" :key="server"
                            :class="tone(state)">{{ names[server] }}: {{ state }}</span>
                    </p>

                    <div class="admin-theme-alert is-error" v-if="error" role="alert">
                        <span>{{ error }}</span>
                    </div>
                    <p class="muted small" v-if="!fits(item)">Update the servers first: this plugin needs a newer version of them.</p>

                    <div class="market-actions">
                        <button class="button" type="button" v-if="next(item)" :disabled="!!busy || !fits(item)"
                            @click="next(item).run()">{{ busy === item.key ? "Working\u2026" : next(item).label }}</button>
                        <template v-if="item.installed">
                            <button class="button button-ghost" type="button" v-if="item.kind === 'plugin'" :disabled="!!busy"
                                @click="run('toggle', item, { enabled: !item.enabled })">{{ item.enabled ? "Turn off" : "Turn on" }}</button>
                            <button class="button button-ghost" type="button" :disabled="!!busy" @click="askRemove(item)">Remove</button>
                        </template>
                        <button class="button button-ghost" type="button" @click="hide">Close</button>
                    </div>
                </div>
            </div>

            <picture-viewer v-if="item && enlarged" :images="item.images" :start="picture" :title="item.name"
                @close="enlarged = false"></picture-viewer>
        </dialog>

        <admin-action-dialog :open="!!dialog" :title="dialog ? dialog.title : ''" :text="dialog ? dialog.text : ''"
            :fields="dialog ? dialog.fields : noFields" :confirm-label="dialog ? dialog.confirm : ''"
            :danger="!!dialog && dialog.danger" :busy="!!busy" :error="dialogError"
            @close="dialog = null" @submit="submit"></admin-action-dialog>
    </div>
</template>

<script>
    /**
     * Installs plugins and themes from the OpenBancho marketplace. For developers only, because a plugin is code that runs on
     * all three servers; the routes behind this page check that again.
     */
    app.component("admin-marketplace-view", {
        template: "#admin-marketplace-view",
        data: () => ({
            view: null,
            tab: "all",
            loading: true,
            error: "",
            /** The key of what something is being done to. Everything else waits, so two changes never cross. */
            busy: "",
            /** The key of what the large view shows. */
            open: "",
            picture: 0,
            enlarged: false,
            dialog: null,
            dialogError: "",
            // One array for as long as no dialog is open: a new one on every render would reset the dialog.
            noFields: [],
            names: { koneko: "Website", bancho: "bancho.jar", lazer: "lazer.jar" }
        }),
        computed: {
            items() {
                const entry = (kind, item) => Object.assign({}, item,
                    { kind, key: kind + ":" + item.id, name: item.name || item.id, images: item.images || [] });

                const downloads = item => typeof item.downloads === "number" ? item.downloads : -1;

                // The most downloaded first. What has no number comes last.
                return this.view.plugins.map(plugin => entry("plugin", plugin))
                    .concat(this.view.themes.map(theme => entry("theme", theme)))
                    .sort((a, b) => downloads(b) - downloads(a) || a.name.localeCompare(b.name));
            },
            tabs() {
                return [
                    { id: "all", label: "All", items: this.items },
                    { id: "plugins", label: "Plugins", items: this.items.filter(item => item.kind === "plugin") },
                    { id: "themes", label: "Themes", items: this.items.filter(item => item.kind === "theme") },
                    { id: "installed", label: "Installed", items: this.items.filter(this.isInstalled) }
                ];
            },
            shown() {
                return this.tabs.find(tab => tab.id === this.tab).items;
            },
            item() {
                return this.view && this.items.find(item => item.key === this.open) || null;
            },
            /** The servers that still have to restart, as a sentence part, or "". */
            pending() {
                if (!this.view) return "";

                return Object.keys(this.names)
                    .filter(server => this.view.plugins.some(plugin => plugin.servers[server] === "restart needed"))
                    .map(server => server === "koneko" ? "the website" : this.names[server])
                    .join(" and ");
            }
        },
        methods: {
            /** An own theme may have no version, which arrives as "". */
            isInstalled(item) {
                return item.installed !== null && item.installed !== undefined;
            },
            downloadsOf(item) {
                return item.downloads === 1 ? "1 download" : this.fmtNumber(item.downloads) + " downloads";
            },
            fits(item) {
                return item.compatible !== false;
            },
            /** The main button of an item, or null when there is nothing left to do. */
            next(item) {
                const install = () => this.run(item.kind === "theme" ? "install-theme" : "install", item);

                if (!this.isInstalled(item)) return { label: "Install", run: install };
                if (item.version && item.version !== item.installed) return { label: "Update", run: install };
                if (item.kind === "theme" && this.view.activeTheme !== item.id) return { label: "Apply", run: () => this.applyTheme(item) };
                return null;
            },
            badges(item) {
                const badges = [];
                const states = Object.values(item.servers || {});

                if (item.kind === "theme" && this.view.activeTheme === item.id) badges.push({ text: "Selected", tone: "is-good" });
                else if (item.kind === "plugin" && item.installed && !item.enabled) badges.push({ text: "Off", tone: "" });
                else if (this.isInstalled(item)) badges.push({ text: "Installed", tone: "is-good" });

                if (states.includes("failed")) badges.push({ text: "Failed", tone: "is-bad" });
                if (states.includes("restart needed")) badges.push({ text: "Restart needed", tone: "is-warn" });
                return badges;
            },
            tone(state) {
                return { "running": "is-good", "failed": "is-bad", "restart needed": "is-warn" }[state] || "";
            },
            /** The address can name a tab: the themes page links to #themes. */
            readTab() {
                const named = window.location.hash.slice(1);
                if (["all", "plugins", "themes", "installed"].includes(named)) this.tab = named;
            },
            show(item) {
                this.error = "";
                this.picture = 0;
                this.open = item.key;
                this.$refs.detail.showModal();
            },
            hide() {
                this.$refs.detail.close();
            },
            closed() {
                this.open = "";
                this.enlarged = false;
            },
            async load(refresh) {
                this.loading = true;
                this.error = "";

                try {
                    this.view = await this.session("GET", "/admin/api/marketplace" + (refresh ? "?refresh=1" : ""));
                } catch (e) {
                    this.error = e.message || "The marketplace could not be loaded.";
                } finally {
                    this.loading = false;
                }
            },
            /** @return whether it worked */
            async run(action, item, more) {
                this.busy = item.key;
                this.error = "";

                try {
                    await this.session("POST", "/admin/api/marketplace/" + action, Object.assign({ id: item.id }, more));

                    // The page is styled when it is loaded, so a change to the active theme needs a new page.
                    if (item.kind === "theme" && this.view.activeTheme === item.id) window.location.reload();
                    else await this.load();
                    return true;
                } catch (e) {
                    this.error = e.message || "That could not be done.";
                    return false;
                } finally {
                    this.busy = "";
                }
            },
            async applyTheme(item) {
                this.busy = item.key;
                this.error = "";

                try {
                    await this.session("POST", "/admin/api/themes/select", { id: item.id });
                    window.location.hash = "themes";
                    window.location.reload();
                } catch (e) {
                    this.error = e.message || "This theme could not be applied.";
                    this.busy = "";
                }
            },
            askRemove(item) {
                // The question is part of the page, which the large view covers.
                this.hide();
                this.dialogError = "";
                this.dialog = {
                    title: "Remove " + item.name,
                    text: item.kind === "plugin"
                        ? "The plugin stops when the servers restart. Its settings and data are kept, so you can install it again later."
                        : this.view.activeTheme === item.id
                            ? "This is the look of the site right now. Removing it brings back the default look."
                            : item.version
                                ? "You can install it again at any time."
                                : "The marketplace does not offer this theme, so you cannot install it again from here.",
                    confirm: "Remove",
                    danger: true,
                    fields: [],
                    run: () => this.run(item.kind === "theme" ? "remove-theme" : "remove", item)
                };
            },
            askKey() {
                this.dialogError = "";
                this.dialog = {
                    title: "Access key",
                    text: "OpenBancho gives a key to servers that may use closed plugins, such as the anticheat.",
                    confirm: "Save",
                    danger: false,
                    fields: [{
                        key: "key",
                        label: "Key",
                        hint: this.view.hasKey ? "Leave it empty to forget the current key." : ""
                    }],
                    run: values => this.run("key", { id: "key", key: "key" }, { key: values.key || "" })
                };
            },
            async submit(values) {
                this.dialogError = "";

                if (await this.dialog.run(values)) {
                    this.dialog = null;
                } else {
                    this.dialogError = this.error;
                    this.error = "";
                }
            }
        },
        created() {
            this.setTitle("Marketplace");
            this.readTab();
            this.load();
        },
        mounted() {
            window.addEventListener("hashchange", this.readTab);
        },
        unmounted() {
            window.removeEventListener("hashchange", this.readTab);
        }
    });
</script>
