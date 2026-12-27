<template id="admin-site-view">
    <div class="admin-page">
        <header class="admin-head">
            <h1>Customize</h1>
            <p class="muted">
                The name, pictures and texts of your server. What it does, and who sees what, is under
                <a href="/admin/settings">Settings</a>.
            </p>
        </header>

        <section class="card" v-if="!site">
            <load-state :loading="loading" :failed="failed" :rows="6" @retry="load"></load-state>
        </section>

        <form v-else class="admin-page" @submit.prevent="save">
            <section class="card site-section">
                <h3>Server</h3>

                <label class="field">
                    <span class="field-label">Server name</span>
                    <input class="filter-input" type="text" v-model="site.server.name" maxlength="40" required>
                </label>
                <label class="field">
                    <span class="field-label">Line under the name</span>
                    <input class="filter-input" type="text" v-model="site.server.tagline" maxlength="120">
                </label>
                <label class="field site-wide">
                    <span class="field-label">Description</span>
                    <textarea class="filter-input" v-model="site.server.description" rows="5" maxlength="4000"></textarea>
                </label>
                <admin-picture-field class="site-wide" v-model="site.home.logo_image" label="Logo"
                    hint="Without one, the first letters of the name are shown."></admin-picture-field>
                <switch-row class="site-wide" v-if="site.home.logo_image" v-model="site.home.logo_only" label="Show only the logo"
                    hint="For a wide logo that already holds the name: it is shown whole, without the circle and the name next to it. The bar is dark, so use a light logo with a transparent background."></switch-row>
            </section>

            <section class="card site-section">
                <h3>Links</h3>

                <label class="field">
                    <span class="field-label">Discord invite</span>
                    <input class="filter-input" type="url" v-model.trim="site.links.discord" maxlength="300"
                        placeholder="https://discord.gg/...">
                </label>
                <label class="field">
                    <span class="field-label">GitHub</span>
                    <input class="filter-input" type="url" v-model.trim="site.links.github" maxlength="300" placeholder="https://">
                </label>
                <label class="field">
                    <span class="field-label">API documentation</span>
                    <input class="filter-input" type="text" inputmode="url" v-model.trim="site.links.api_docs" maxlength="300"
                        placeholder="https://">
                </label>
                <p class="muted small site-wide">Links you leave empty are not shown.</p>
            </section>

            <section class="card site-section">
                <h3>Players without their own pictures</h3>

                <div class="picture-field">
                    <span class="field-label">Default profile picture</span>
                    <div class="picture-field-row">
                        <img class="picture-field-preview is-avatar" :src="avatar" alt="The current default profile picture">
                        <label class="button button-ghost button-small picture-field-button" :class="{ 'is-busy': avatarBusy }">
                            {{ avatarBusy ? "Uploading..." : "Upload" }}
                            <input class="visually-hidden" type="file" accept="image/png,image/jpeg,image/webp" :disabled="avatarBusy"
                                aria-label="Upload: Default profile picture" @change="uploadAvatar">
                        </label>
                    </div>
                    <p class="error small" v-if="avatarError" role="alert">{{ avatarError }}</p>
                    <p class="muted small">Changes as soon as you upload it. The middle of the picture is used as a square.</p>
                </div>

                <admin-picture-field v-model="site.server.profile_banner" label="Default profile banner" absolute
                    hint="Shown on profiles here and in osu!lazer. A wide picture works best."></admin-picture-field>
            </section>

            <section class="card site-section">
                <h3>Front page</h3>

                <admin-picture-field class="site-wide" v-model="site.home.hero_image" label="Background picture or video" video
                    hint="A picture or an MP4 video, up to 8 MB."></admin-picture-field>
                <label class="field">
                    <span class="field-label">Announcement</span>
                    <input class="filter-input" type="text" v-model="site.home.announcement" maxlength="200">
                </label>
                <label class="field">
                    <span class="field-label">Announcement link</span>
                    <input class="filter-input" type="text" inputmode="url" v-model.trim="site.home.announcement_link" maxlength="300">
                </label>
                <p class="muted small site-wide">Which lists are on it is under <a href="/admin/settings">Settings, Frontend</a>.</p>
            </section>

            <div class="card site-save">
                <button class="button" type="submit" :disabled="busy">{{ busy ? "Saving..." : "Save" }}</button>
                <p class="error" v-if="error" role="alert">{{ error }}</p>
                <p class="muted" v-else-if="saved" role="status">Saved.</p>
            </div>
        </form>
    </div>
</template>

<script>
    /** How the server looks. */
    app.component("admin-site-view", {
        template: "#admin-site-view",
        data: () => ({
            loading: true, failed: "", busy: false, error: "", saved: false,
            site: null,
            avatar: "", avatarBusy: false, avatarError: ""
        }),
        methods: {
            async load() {
                this.loading = true;
                this.failed = "";

                try {
                    const answer = await this.session("GET", "/admin/api/site");

                    this.site = answer.site;
                } catch (e) {
                    this.failed = "unreachable";
                } finally {
                    this.loading = false;
                }
            },
            async save() {
                this.busy = true;
                this.error = "";
                this.saved = false;

                try {
                    // Only what is on this page: the rest may have been changed on the settings page meanwhile.
                    const { name, tagline, description, profile_banner } = this.site.server;
                    const { hero_image, logo_image, logo_only, announcement, announcement_link } = this.site.home;

                    await this.session("POST", "/admin/api/site", { site: {
                        server: { name, tagline, description, profile_banner },
                        links: this.site.links,
                        home: { hero_image, logo_image, logo_only, announcement, announcement_link }
                    } });
                    this.saved = true;
                } catch (e) {
                    this.error = e.message;
                } finally {
                    this.busy = false;
                }
            },
            async uploadAvatar(event) {
                const file = event.target.files[0];
                event.target.value = "";

                if (!file) return;

                this.avatarBusy = true;
                this.avatarError = "";

                try {
                    await this.sendFile("/admin/api/site/avatar", await this.square(file));
                    this.showAvatar();
                } catch (e) {
                    this.avatarError = e.message;
                } finally {
                    this.avatarBusy = false;
                }
            },
            /** The middle of the picture as a PNG, which is the only thing the server takes. */
            async square(file) {
                const picture = await createImageBitmap(file).catch(() => null);

                if (!picture) throw new Error("This file is not a picture.");

                const side = Math.min(picture.width, picture.height);
                const size = Math.min(side, 512);
                const canvas = document.createElement("canvas");

                canvas.width = canvas.height = size;
                canvas.getContext("2d").drawImage(picture, (picture.width - side) / 2, (picture.height - side) / 2,
                    side, side, 0, 0, size, size);

                return new Promise(done => canvas.toBlob(done, "image/png"));
            },
            showAvatar() {
                // Another address each time, or the browser keeps showing the old picture.
                this.avatar = this.avatarOf("default") + "?" + Date.now();
            }
        },
        created() {
            this.setTitle("Customize");
            this.showAvatar();
            this.load();
        }
    });
</script>
