<template id="admin-marketplace-view">
    <div class="admin-page">
        <section class="card">
            <h2>Marketplace</h2>
            <p class="muted small">
                One plugin works on the website, on bancho.jar and on lazer.jar. A change takes effect when the servers restart.
            </p>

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
                <span>Downloads are turned off. Set MARKETPLACE_URL in .env to turn them on.</span>
            </div>

            <div class="admin-action-row" v-if="view && view.available">
                <button class="button button-ghost button-small" type="button" :disabled="!!busy" @click="load(true)">
                    {{ loading ? "Checking\u2026" : "Check for updates" }}
                </button>
                <button class="button button-ghost button-small" type="button" :disabled="!!busy" @click="askKey">
                    {{ view.hasKey ? "Change access key" : "Enter access key" }}
                </button>
            </div>
        </section>

        <div class="skeleton-rows" v-if="loading && !view">
            <div class="skeleton skeleton-row" v-for="n in 4" :key="n"></div>
        </div>

        <template v-if="view">
            <section class="card" v-for="group in groups" :key="group.title">
                <h3>{{ group.title }}</h3>
                <p class="muted small" v-if="!group.plugins.length">{{ group.empty }}</p>

                <ul class="market-list" v-else>
                    <li class="market-item" v-for="plugin in group.plugins" :key="plugin.id">
                        <div class="market-text">
                            <h4 class="market-name">
                                {{ plugin.name || plugin.id }}
                                <span class="muted small">{{ plugin.installed || plugin.version }}</span>
                            </h4>
                            <p class="small" v-if="plugin.description">{{ plugin.description }}</p>
                            <p class="muted small" v-if="plugin.author">
                                By {{ plugin.author }}<template v-if="plugin.free">, free under the AGPL-3.0</template><template
                                    v-if="plugin.source">, <a :href="plugin.source" download>source code</a></template>
                            </p>
                            <p class="muted small" v-else>Not offered by the marketplace right now.</p>

                            <p class="admin-badges" v-if="Object.keys(plugin.servers).length">
                                <span class="admin-badge" v-for="(state, server) in plugin.servers" :key="server"
                                    :class="tone(state)">{{ names[server] }}: {{ state }}</span>
                            </p>
                        </div>

                        <div class="market-actions">
                            <button class="button button-small" type="button" v-if="!plugin.installed"
                                :disabled="!!busy || !plugin.compatible" @click="run('install', plugin)">
                                {{ busy === plugin.id ? "Installing\u2026" : "Install" }}
                            </button>
                            <template v-else>
                                <button class="button button-small" type="button" v-if="hasUpdate(plugin)"
                                    :disabled="!!busy || !plugin.compatible" @click="run('install', plugin)">
                                    {{ busy === plugin.id ? "Updating\u2026" : "Update to " + plugin.version }}
                                </button>
                                <button class="button button-ghost button-small" type="button" :disabled="!!busy"
                                    @click="run('toggle', plugin, { enabled: !plugin.enabled })">
                                    {{ plugin.enabled ? "Turn off" : "Turn on" }}
                                </button>
                                <button class="button button-ghost button-small" type="button" :disabled="!!busy"
                                    @click="askRemove(plugin)">Remove</button>
                            </template>
                            <span class="muted small" v-if="plugin.compatible === false">Update the servers first</span>
                        </div>
                    </li>
                </ul>
            </section>

            <section class="card" v-if="view.themes.length">
                <h3>Themes</h3>
                <p class="muted small">
                    A theme changes the look of the website for everyone, right away.
                    <a href="/admin/themes">Turn a theme off</a>
                </p>

                <ul class="market-list">
                    <li class="market-item" v-for="theme in view.themes" :key="theme.id">
                        <span class="market-swatch" aria-hidden="true" :style="swatch(theme)"></span>
                        <div class="market-text">
                            <h4 class="market-name">{{ theme.name }}</h4>
                            <p class="small">{{ theme.description }}</p>
                        </div>
                        <div class="market-actions">
                            <span class="admin-badge is-good" v-if="view.activeTheme === theme.id">active</span>
                            <button class="button button-small" type="button" v-else :disabled="!!busy"
                                @click="run('theme', theme)">Use this theme</button>
                        </div>
                    </li>
                </ul>
            </section>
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
            loading: true,
            error: "",
            /** The id something is being done to, or "key". Everything else waits, so two changes never cross. */
            busy: "",
            dialog: null,
            dialogError: "",
            // One array for as long as no dialog is open: a new one on every render would reset the dialog.
            noFields: [],
            names: { koneko: "Website", bancho: "bancho.jar", lazer: "lazer.jar" }
        }),
        computed: {
            groups() {
                const plugins = this.view.plugins;

                return [
                    { title: "Installed", empty: "No plugins are installed.", plugins: plugins.filter(plugin => plugin.installed) },
                    { title: "Available", empty: "There is nothing else to install.", plugins: plugins.filter(plugin => !plugin.installed) }
                ];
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
            hasUpdate(plugin) {
                return plugin.version && plugin.version !== plugin.installed;
            },
            tone(state) {
                return { "running": "is-good", "failed": "is-bad", "restart needed": "is-warn" }[state] || "";
            },
            swatch(theme) {
                const colours = theme.css_variables || {};

                return {
                    background: colours["--page-bg"] || theme.accent_color,
                    borderColor: colours["--accent"] || theme.accent_color
                };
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
                this.busy = item.id;
                this.error = "";

                try {
                    await this.session("POST", "/admin/api/marketplace/" + action, Object.assign({ id: item.id }, more));
                    await this.load();

                    // The page is styled when it is loaded, so the new look needs a new page.
                    if (action === "theme") window.location.reload();
                    return true;
                } catch (e) {
                    this.error = e.message || "That could not be done.";
                    return false;
                } finally {
                    this.busy = "";
                }
            },
            askRemove(plugin) {
                this.dialogError = "";
                this.dialog = {
                    title: "Remove " + (plugin.name || plugin.id),
                    text: "The plugin stops when the servers restart. Its settings and data are kept, so you can install it again later.",
                    confirm: "Remove",
                    danger: true,
                    fields: [],
                    run: () => this.run("remove", plugin)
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
                    run: values => this.run("key", { id: "key" }, { key: values.key || "" })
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
            this.load();
        }
    });
</script>
