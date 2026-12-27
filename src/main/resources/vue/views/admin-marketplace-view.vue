<template id="admin-marketplace-view">
    <div class="admin-page">
        <header class="admin-head">
            <h1>Marketplace</h1>
            <p class="muted">
                One plugin works on the website, on bancho.jar and on lazer.jar, and starts when the servers restart.
                Themes need no restart.
            </p>
        </header>

        <section class="card" v-if="view && !item || pending || error || view && (view.error || view.keyError || !view.available)">
            <div class="admin-theme-alert is-warning" v-if="pending" role="status">
                <span>Restart {{ pending }} to finish the changes.</span>
            </div>
            <div class="admin-theme-alert is-error" v-if="error" role="alert">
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

            <div class="market-bar" v-if="view && !item">
                <div class="market-tabs" role="group" aria-label="What to show">
                    <button class="market-tab" type="button" v-for="entry in tabs" :key="entry.id" :aria-pressed="tab === entry.id"
                        @click="pick(entry.id)">{{ entry.label }} <span class="market-count">{{ entry.items.length }}</span></button>
                </div>

                <input class="filter-input market-search" type="search" v-model="query" placeholder="Search plugins and themes"
                    aria-label="Search plugins and themes" autocomplete="off">

                <div class="market-tools" v-if="view.available">
                    <button class="button button-ghost button-small" type="button" :disabled="!!busy" @click="load(true)">
                        <i class="fas fa-sync-alt" aria-hidden="true"></i>{{ loading ? "Checking\u2026" : "Check for updates" }}
                    </button>
                    <button class="button button-ghost button-small" type="button" :disabled="!!busy" @click="askKey">
                        <i class="fas fa-key" aria-hidden="true"></i>{{ view.hasKey ? "Change access key" : "Enter access key" }}
                    </button>
                </div>
            </div>
        </section>

        <div class="skeleton-rows" v-if="loading && !view">
            <div class="skeleton skeleton-row" v-for="n in 4" :key="n"></div>
        </div>

        <template v-if="view && !item">
            <section class="card" v-if="!shown.length">
                <p class="muted">{{ query.trim() ? "Nothing matches \u201c" + query.trim() + "\u201d."
                    : tab === "installed" ? "Nothing is installed yet." : "There is nothing here right now." }}</p>
            </section>

            <ul class="market-grid is-shop" v-else>
                <li class="market-card row-link" v-for="entry in shown" :key="entry.key">
                    <market-picture :src="entry.images[0]" :name="entry.name" :colours="entry.css_variables"></market-picture>

                    <div class="market-body">
                        <p class="market-kind" :class="'is-' + entry.kind">
                            <i :class="iconOf(entry)" aria-hidden="true"></i>{{ kindOf(entry) }}
                        </p>
                        <h3 class="market-name">
                            <button class="market-title row-main" type="button" @click="show(entry)">{{ entry.name }}</button>
                        </h3>
                        <p class="muted small market-author" v-if="entry.author"><i class="fas fa-user" aria-hidden="true"></i>{{ entry.author }}</p>
                        <p class="small market-summary" v-if="entry.description">{{ entry.description }}</p>
                    </div>

                    <dl class="market-stats">
                        <div v-for="stat in stats(entry).slice(0, 2)" :key="stat.label">
                            <dt>{{ stat.label }}</dt>
                            <dd>{{ stat.value }}</dd>
                        </div>
                    </dl>

                    <div class="market-foot">
                        <p class="market-state" :class="stateOf(entry).tone">
                            <i :class="stateOf(entry).icon" aria-hidden="true"></i>{{ stateOf(entry).text }}
                        </p>
                        <button class="button" type="button" v-if="next(entry)" :disabled="!!busy || !fits(entry)"
                            @click="next(entry).run()">{{ busy === entry.key ? "Working\u2026" : next(entry).label }}</button>
                        <button class="button button-ghost" type="button" v-else @click="show(entry)">Details</button>
                    </div>
                </li>
            </ul>
        </template>

        <!-- One plugin or theme. It has an address of its own, so the back button of the browser returns to the list. -->
        <template v-if="view && item">
            <p class="market-back">
                <a class="button button-ghost button-small" :href="'#' + tab"><i class="fas fa-arrow-left" aria-hidden="true"></i>All plugins and themes</a>
            </p>

            <div class="market-detail-grid">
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

                    <dl class="market-stats is-large">
                        <div v-for="stat in stats(item)" :key="stat.label">
                            <i :class="stat.icon" aria-hidden="true"></i>
                            <dt>{{ stat.label }}</dt>
                            <dd>{{ stat.value }}</dd>
                        </div>
                    </dl>
                </div>

                <div class="market-about">
                    <section class="card">
                        <p class="market-kind" :class="'is-' + item.kind"><i :class="iconOf(item)" aria-hidden="true"></i>{{ kindOf(item) }}</p>
                        <h2 class="market-name">{{ item.name }}</h2>
                        <p class="market-lead" v-if="item.description">{{ item.description }}</p>

                        <p class="market-state" :class="stateOf(item).tone">
                            <i :class="stateOf(item).icon" aria-hidden="true"></i>{{ stateOf(item).text }}
                        </p>

                        <div class="market-actions">
                            <button class="button" type="button" v-if="next(item)" :disabled="!!busy || !fits(item)"
                                @click="next(item).run()">{{ busy === item.key ? "Working\u2026" : next(item).label }}</button>
                            <template v-if="isInstalled(item)">
                                <button class="button button-ghost" type="button" v-if="item.kind === 'plugin'" :disabled="!!busy"
                                    @click="run('toggle', item, { enabled: !item.enabled })">{{ item.enabled ? "Turn off" : "Turn on" }}</button>
                                <button class="button button-ghost" type="button" :disabled="!!busy" @click="askRemove(item)">Remove</button>
                            </template>
                        </div>
                    </section>

                    <section class="card">
                        <h3>Details</h3>
                        <dl class="market-facts">
                            <div v-for="fact in facts(item)" :key="fact.label">
                                <dt>{{ fact.label }}</dt>
                                <dd :class="{ 'is-code': fact.code }">{{ fact.value }}</dd>
                            </div>
                            <div v-if="serversOf(item).length">
                                <dt>Runs on</dt>
                                <dd class="admin-badges">
                                    <span class="admin-badge" v-for="server in serversOf(item)" :key="server.name"
                                        :class="tone(server.state)">{{ server.name }}{{ server.state ? ": " + server.state : "" }}</span>
                                </dd>
                            </div>
                            <div v-if="coloursOf(item).length">
                                <dt>Colours</dt>
                                <dd class="market-colours">
                                    <span v-for="(colour, index) in coloursOf(item)" :key="index" :style="{ background: colour }" aria-hidden="true"></span>
                                </dd>
                            </div>
                            <div v-if="item.source">
                                <dt>Source code</dt>
                                <dd><a :href="item.source" download>Download</a></dd>
                            </div>
                        </dl>
                    </section>
                </div>

                <section class="card market-text" v-if="item.details">
                    <h2>{{ item.kind === "theme" ? "About this theme" : "About this plugin" }}</h2>
                    <div class="market-details">
                        <p v-for="(part, index) in partsOf(item)" :key="index"><strong v-if="part.title">{{ part.title }}</strong>{{ part.text }}</p>
                    </div>
                </section>
            </div>

            <picture-viewer v-if="enlarged" :images="item.images" :start="picture" :title="item.name"
                @close="enlarged = false"></picture-viewer>
        </template>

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
            query: "",
            /** How far down the list was when something in it was opened. */
            scrolled: 0,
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
                const words = this.query.trim().toLowerCase().split(/\s+/).filter(Boolean);

                return this.tabs.find(tab => tab.id === this.tab).items.filter(item => {
                    const text = [item.name, item.author, item.description, item.id].join(" ").toLowerCase();
                    return words.every(word => text.includes(word));
                });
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
            kindOf(item) {
                return item.kind === "theme" ? "Theme" : "Plugin";
            },
            iconOf(item) {
                return item.kind === "theme" ? "fas fa-paint-roller" : "fas fa-plug";
            },
            stats(item) {
                return [
                    { label: "Downloads", icon: "fas fa-download",
                        value: typeof item.downloads === "number" ? this.fmtNumber(item.downloads) : "Not counted" },
                    { label: "Version", icon: "fas fa-code-branch", value: item.version || item.installed || "-" },
                    { label: "Author", icon: "fas fa-user", value: item.author || "Unknown" }
                ];
            },
            /** Where things stand with an item: the one line above its button. */
            stateOf(item) {
                const states = Object.values(item.servers || {});

                if (!this.fits(item)) return { text: "Needs a newer server", tone: "is-warn", icon: "fas fa-exclamation-circle" };
                if (states.includes("failed")) return { text: "Does not start", tone: "is-bad", icon: "fas fa-exclamation-circle" };
                if (states.includes("restart needed")) return { text: "Restart needed", tone: "is-warn", icon: "fas fa-sync-alt" };

                if (this.isInstalled(item)) {
                    if (item.version && item.version !== item.installed) {
                        return { text: "Version " + item.version + " is available", tone: "is-warn", icon: "fas fa-arrow-up" };
                    }
                    if (item.kind === "theme" && this.view.activeTheme === item.id) {
                        return { text: "In use", tone: "is-good", icon: "fas fa-check-circle" };
                    }
                    if (item.kind === "plugin" && !item.enabled) return { text: "Turned off", tone: "", icon: "fas fa-power-off" };
                    return { text: "Installed", tone: "is-good", icon: "fas fa-check-circle" };
                }

                return item.kind === "theme" || item.free ? { text: "Free", tone: "is-info", icon: "fas fa-gift" }
                    : { text: "Included in your access key", tone: "is-info", icon: "fas fa-key" };
            },
            facts(item) {
                const size = item.size >= 1e6 ? this.fmtDecimal(item.size / 1e6, 1) + " MB" : Math.ceil(item.size / 1e3) + " KB";

                return [
                    { label: "ID", value: item.id, code: true },
                    { label: "Latest version", value: item.version || "Not offered by the marketplace right now" },
                    { label: "Installed version", value: item.installed },
                    { label: "Licence", value: item.kind === "plugin" && item.version ? (item.free ? "AGPL-3.0, free" : "Closed") : "" },
                    { label: "Size", value: item.size ? size : "" },
                    { label: "SHA-256", value: item.sha256, code: true }
                ].filter(fact => fact.value);
            },
            serversOf(item) {
                const states = item.servers || {};

                return Object.keys(this.names).filter(server => server in states || (item.runsOn || []).includes(server))
                    .map(server => ({ name: this.names[server], state: this.isInstalled(item) ? states[server] || "" : "" }));
            },
            coloursOf(item) {
                const colours = item.css_variables || {};

                return ["--page-bg", "--panel", "--text", "--accent"].map(name => colours[name]).filter(Boolean);
            },
            /** "Website: the pages ..." starts with what it is about. */
            partsOf(item) {
                return item.details.split(/\n+/).filter(line => line.trim()).map(line => {
                    const [, title, text] = line.match(/^([^.:]{2,40}): (.+)$/) || [null, "", line];

                    return { title, text: title ? text.charAt(0).toUpperCase() + text.slice(1) : text };
                });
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
            tone(state) {
                return { "running": "is-good", "failed": "is-bad", "restart needed": "is-warn" }[state] || "";
            },
            /** The address names a tab, like #themes, or one item, like #plugin/discord. */
            readAddress() {
                // Ids hold only plain letters, digits and dashes, so there is nothing to decode.
                const named = window.location.hash.slice(1);
                const [, kind, id] = named.match(/^(plugin|theme)\/([\w.-]+)$/) || [];

                if (["all", "plugins", "themes", "installed"].includes(named)) this.tab = named;

                const open = kind ? kind + ":" + id : "";

                if (open === this.open) return;

                if (open && !this.open) this.scrolled = window.scrollY;
                this.open = open;
                this.picture = 0;
                this.enlarged = false;
                this.error = "";
                this.$nextTick(() => window.scrollTo(0, open ? 0 : this.scrolled));
            },
            pick(tab) {
                this.tab = tab;
                window.history.replaceState(null, "", "#" + tab);
            },
            show(item) {
                window.location.hash = item.kind + "/" + item.id;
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
            this.readAddress();
            this.load();
        },
        mounted() {
            window.addEventListener("hashchange", this.readAddress);
        },
        unmounted() {
            window.removeEventListener("hashchange", this.readAddress);
        }
    });
</script>
