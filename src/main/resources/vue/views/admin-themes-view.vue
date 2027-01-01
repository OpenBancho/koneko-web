<template id="admin-themes-view">
    <div class="admin-page">
        <header class="admin-head">
            <h1>Themes</h1>
            <p class="muted">Choose how the website looks for everyone. It changes right away.</p>
            <div class="form-actions" v-if="state">
                <koneko-slot name="admin.themes"></koneko-slot>
                <a class="button button-ghost" href="/admin/marketplace#themes" v-if="state.marketplace">Get more themes</a>
            </div>
        </header>

        <section class="card" v-if="error || (state && state.error)">
            <div class="admin-theme-alert is-error" v-if="error" role="alert">
                <span>{{ error }}</span>
            </div>
            <!-- A problem the server still has, so there is nothing to dismiss. -->
            <div class="admin-theme-alert is-warning" v-if="state && state.error" role="alert">
                <span>{{ state.error }}</span>
            </div>
        </section>

        <div class="skeleton-rows" v-if="loading">
            <div class="skeleton skeleton-row" v-for="n in 4" :key="n"></div>
        </div>

        <ul class="market-grid" v-if="state">
            <li class="market-card" v-for="theme in themes" :key="theme.id" :class="{ 'is-selected': selected(theme) }">
                <button class="market-open" type="button" v-if="theme.image" :aria-label="'Enlarge the picture of ' + theme.name"
                    @click="enlarged = theme">
                    <market-picture :src="theme.image" :name="theme.name" :colours="theme.css_variables"></market-picture>
                </button>
                <market-picture v-else :name="theme.name" :alt="'Colours of ' + theme.name"
                    :colours="theme.css_variables"></market-picture>

                <div class="market-body">
                    <h3 class="market-name">{{ theme.name }}</h3>
                    <p class="muted small" v-if="theme.own">Made here by {{ theme.author }}</p>
                    <p class="muted small" v-else-if="theme.author">By {{ theme.author }}</p>
                </div>

                <div class="market-foot">
                    <span class="admin-badge is-good" v-if="selected(theme)">Selected</span>
                    <button class="button button-small" type="button" v-else :disabled="!!busy" @click="apply(theme)">
                        {{ busy === theme.name ? "Applying\u2026" : "Apply" }}
                    </button>
                    <koneko-slot name="admin.theme" v-if="theme.id" :context="{ theme }"></koneko-slot>
                    <button class="button button-small button-ghost is-danger" type="button" v-if="theme.own" :disabled="!!busy"
                        :aria-label="'Delete ' + theme.name" @click="remove(theme)"><i class="fas fa-trash" aria-hidden="true"></i></button>
                </div>
            </li>
        </ul>

        <picture-viewer v-if="enlarged" :images="[enlarged.image]" :title="enlarged.name"
            @close="enlarged = null"></picture-viewer>

        <!-- Only for a theme that carries scripts on a server that allows them, so it stays a real question. -->
        <admin-action-dialog :open="!!asking" :title="asking ? asking.name + ' contains scripts' : ''"
            text="They run in a separate frame that cannot read the page, the login or the network. They can still make the site look wrong or slow. Without them, the rest of the theme works as usual."
            :fields="consentFields" confirm-label="Apply" :busy="!!busy" :error="error"
            @close="asking = null" @submit="values => send(asking, values.scripts.length > 0)"></admin-action-dialog>
    </div>
</template>

<script>
    /** Picks the look of the site from the installed themes. Installing and removing them is the marketplace's job. */
    app.component("admin-themes-view", {
        template: "#admin-themes-view",
        data: () => ({
            state: null,
            loading: true,
            error: "",
            busy: "",
            enlarged: null,
            asking: null,
            // One array for good: a new one on every render would reset the dialog.
            consentFields: [{
                key: "scripts", type: "checks", label: "Scripts",
                options: [{ value: "yes", label: "Run them, I trust this theme" }]
            }]
        }),
        computed: {
            themes() {
                const standard = { id: null, name: "Default", image: "/theme-default.webp" };

                return [standard].concat(this.state.themes);
            }
        },
        methods: {
            selected(theme) {
                return this.state.activeThemeId === theme.id;
            },
            async load() {
                try {
                    this.state = await this.session("GET", "/admin/api/themes");
                } catch (e) {
                    this.error = e.message || "The themes could not be loaded.";
                } finally {
                    this.loading = false;
                }
            },
            async remove(theme) {
                if (!await this.ask({ title: "Delete " + theme.name + "?", text: this.selected(theme)
                    ? "It is in use. The site goes back to the default look." : "This cannot be undone.", confirm: "Delete", danger: true })) return;

                try {
                    await this.session("POST", "/admin/api/themes/delete", { id: theme.id });
                    if (this.selected(theme)) this.reload(); else await this.load();
                } catch (e) {
                    this.toast(e.message || "The theme could not be deleted.", "error");
                }
            },
            // The page is styled when it is loaded, so a new look needs a new page.
            reload() {
                window.location.reload();
            },
            apply(theme) {
                this.error = "";

                if (theme.scripts) {
                    this.asking = theme;
                } else {
                    this.send(theme, false);
                }
            },
            async send(theme, jsConsent) {
                this.busy = theme.name;
                this.error = "";

                try {
                    await this.session("POST", "/admin/api/themes/" + (theme.id ? "select" : "reset"), { id: theme.id, jsConsent });
                    this.reload();
                } catch (e) {
                    this.error = e.message || "This theme could not be applied.";
                    this.busy = "";
                }
            }
        },
        created() {
            this.setTitle("Themes");
            this.load();
        }
    });
</script>
