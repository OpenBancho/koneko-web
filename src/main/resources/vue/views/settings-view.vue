<template id="settings-view">
    <div class="page">
        <site-nav></site-nav>
        <page-head title="Settings" icon="fas fa-cog"></page-head>

        <koneko-slot name="settings.top"></koneko-slot>
        <koneko-slot name="page.top"></koneko-slot>

        <section class="card" v-if="loading">
            <div class="skeleton skeleton-title"></div>
            <div class="skeleton-lines">
                <div class="skeleton skeleton-line" v-for="n in 4" :key="n"></div>
            </div>
        </section>

        <section class="card" v-else-if="!info">
            <h2>Settings</h2>
            <p class="muted">{{ error || "Log in to change your account." }}</p>
            <a class="button" href="/login">Log in</a>
        </section>

        <template v-else>
            <section class="card settings-head">
                <button class="avatar-picker" type="button" @click="chooseAvatar"
                    aria-label="Choose a new profile picture">
                    <img class="settings-avatar" :src="avatar" :alt="info.name">
                    <span class="avatar-picker-label">Change</span>
                </button>
                <!--
                    Hidden inline as well as in the stylesheet: /css/koneko.css is
                    served from a stable path, so a stale cached copy must never be
                    able to expose the browser's own file button.
                -->
                <input ref="avatarInput" class="avatar-input" type="file" hidden
                    style="display: none"
                    accept="image/png,image/jpeg" @change="openAvatarEditor">

                <div>
                    <h2>{{ info.name }}</h2>
                    <p class="muted small">
                        <span :class="flagClass(info.country)"></span>
                        {{ (info.country || "").toUpperCase() }}
                        &middot; joined {{ fmtDate(info.creation_time) }}
                    </p>
                    <p class="settings-tags">
                        <span class="badge" v-if="info.custom_badge_name">{{ info.custom_badge_name }}</span>
                        <span class="badge badge-quiet" v-if="donor">Supporter until {{ fmtDate(info.donor_end) }}</span>
                        <span class="badge badge-warn" v-if="silenced">Silenced until {{ fmtDate(info.silence_end) }}</span>
                    </p>
                    <p class="muted small">
                        <a :href="'/u/' + info.id">View public profile</a>
                    </p>
                </div>
            </section>

            <p class="form-note" v-if="notice">{{ notice }}</p>
            <p class="form-error" v-if="error">{{ error }}</p>

            <section class="card settings-section">
                <div class="settings-about">
                    <h3>Profile</h3>
                    <p class="muted small">Everything here is shown on your public profile.</p>
                </div>

                <div class="settings-fields">
                    <form class="stack" @submit.prevent="save('update', profile, 'Profile saved.')">
                        <label class="field">
                            <span class="field-label">Default mode</span>
                            <select-box><select v-model.number="profile.preferred_mode">
                                <option v-for="mode in modes" :key="mode" :value="mode">
                                    {{ modeName(mode) }}
                                </option>
                            </select></select-box>
                        </label>

                        <label class="field">
                            <span class="field-label">Play style</span>
                            <span class="checks">
                                <label class="check" v-for="style in playStyles" :key="style.bit">
                                    <input type="checkbox" :value="style.bit" v-model="styleBits">
                                    <span>{{ style.label }}</span>
                                </label>
                            </span>
                        </label>

                        <label class="field">
                            <span class="field-label">Userpage</span>
                            <textarea class="filter-input" rows="8" v-model="profile.userpage_content"
                                placeholder="Tell people about yourself"></textarea>
                        </label>

                        <label class="field" v-for="entry in aboutFields" :key="entry.id">
                            <span class="field-label">{{ entry.label }}</span>
                            <input class="filter-input" type="text" maxlength="100" v-model.trim="profile[entry.id]"
                                :placeholder="entry.placeholder">
                        </label>

                        <button class="button" type="submit" :disabled="busy">Save profile</button>
                    </form>
                </div>
            </section>

            <settings-crop-dialog ref="cropDialog" @saved="onCropSaved" @error="onCropError"></settings-crop-dialog>

            <section class="card settings-section">
                <div class="settings-about">
                    <h3>Supporter</h3>
                </div>

                <div class="settings-fields">
                    <!--
                        Locked accounts get the same panel behind a blur with one line
                        on top, instead of a status paragraph plus a wall of disabled
                        fields: there is nothing to read here until it is unlocked.
                        The inputs stay disabled underneath, so the blur is decoration
                        and not the thing keeping them out.
                    -->
                    <div class="locked" :class="{ 'is-locked': !donor }">
                        <div class="locked-veil" v-if="!donor">
                            <span>You will need supporter for this</span>
                        </div>

                        <div class="locked-body">
                            <form class="stack" @submit.prevent="changeUsername">
                                <label class="field">
                                    <span class="field-label">Username</span>
                                    <input class="filter-input" type="text" v-model="username.name"
                                        :disabled="!donor" maxlength="15" :placeholder="info.name">
                                    <span class="field-hint muted small">
                                        2-15 characters. Signs you out of the game client.
                                    </span>
                                </label>

                                <label class="field">
                                    <span class="field-label">Current password</span>
                                    <input class="filter-input" type="password" v-model="username.current_password"
                                        autocomplete="current-password" :disabled="!donor">
                                </label>

                                <button class="button" type="submit"
                                    :disabled="busy || !donor || !username.name.trim() || !username.current_password">
                                    Change username
                                </button>
                            </form>

                            <hr class="settings-split">

                            <!-- The cover shown at the top of your profile. -->
                            <div class="stack">
                                <input ref="bannerInput" class="avatar-input" type="file" hidden
                                    accept="image/png,image/jpeg" @change="openBannerEditor">

                                <div class="field">
                                    <span class="field-label">Profile banner</span>
                                    <span class="field-hint muted small">
                                        The picture at the top of your profile. PNG or JPEG,
                                        up to 4 MB; a wide image works best.
                                    </span>
                                </div>

                                <div class="banner-preview" v-if="bannerUrl">
                                    <img :src="bannerUrl" alt="">
                                </div>

                                <div class="settings-actions">
                                    <button class="button" type="button"
                                        :disabled="busy || bannerUploading || !donor" @click="chooseBanner">
                                        {{ bannerUploading ? "Uploading…" : (bannerPath ? "Replace banner" : "Upload banner") }}
                                    </button>
                                    <button class="button button-ghost" type="button"
                                        :disabled="busy || bannerUploading || !donor || !bannerPath"
                                        @click="clearBanner">
                                        Remove banner
                                    </button>
                                </div>
                            </div>

                            <hr class="settings-split">

                            <!-- The picture behind the whole profile page. -->
                            <div class="stack">
                                <input ref="backgroundInput" class="avatar-input" type="file" hidden
                                    accept="image/png,image/jpeg" @change="onBackgroundPicked">

                                <div class="field">
                                    <span class="field-label">Profile background</span>
                                    <span class="field-hint muted small">
                                        The picture behind your whole profile page. PNG or JPEG,
                                        at least 320px on each side; large images are scaled down
                                        to fit before they are uploaded. A dark, calm picture
                                        keeps the text readable.
                                    </span>
                                </div>

                                <div class="background-preview" v-if="backgroundUrl">
                                    <img :src="backgroundUrl" alt="">
                                </div>

                                <div class="settings-actions">
                                    <button class="button" type="button"
                                        :disabled="busy || backgroundUploading || !donor" @click="chooseBackground">
                                        {{ backgroundUploading ? "Uploading…" : (backgroundPath ? "Replace background" : "Upload background") }}
                                    </button>
                                    <button class="button button-ghost" type="button"
                                        :disabled="busy || backgroundUploading || !donor || !backgroundPath"
                                        @click="clearBackground">
                                        Remove background
                                    </button>
                                </div>
                            </div>

                            <hr class="settings-split">

                            <!-- The colours of the profile page: accent and panels. -->
                            <div class="stack">
                                <div class="field">
                                    <span class="field-label">Profile colour scheme</span>
                                    <span class="field-hint muted small">
                                        Shown to everyone who visits your profile. The primary colour is
                                        the accent (buttons, links, highlights); the secondary colour tints
                                        the panels everything sits on. Pick them, or let both follow your
                                        background.
                                    </span>
                                </div>

                                <div class="swatch-group">
                                    <span class="swatch-label">Primary</span>
                                    <div class="swatch-row">
                                        <button class="swatch" type="button" v-for="preset in colorPresets"
                                            :key="'p' + preset.value" :title="preset.label" :aria-label="'Primary ' + preset.label"
                                            :class="{ active: colorDraft === preset.value }"
                                            :style="{ background: preset.value }" :disabled="!donor"
                                            @click="colorDraft = preset.value"></button>

                                        <label class="swatch-custom" title="Custom primary colour">
                                            <input type="color" v-model="colorDraft" :disabled="!donor"
                                                aria-label="Custom primary colour">
                                        </label>

                                        <span class="swatch-value muted small">{{ colorDraft || "Default" }}</span>
                                    </div>
                                </div>

                                <div class="swatch-group">
                                    <span class="swatch-label">Secondary</span>
                                    <div class="swatch-row">
                                        <button class="swatch" type="button" v-for="preset in colorPresets"
                                            :key="'s' + preset.value" :title="preset.label" :aria-label="'Secondary ' + preset.label"
                                            :class="{ active: colorDraft2 === preset.value }"
                                            :style="{ background: preset.value }" :disabled="!donor"
                                            @click="colorDraft2 = preset.value"></button>

                                        <label class="swatch-custom" title="Custom secondary colour">
                                            <input type="color" v-model="colorDraft2" :disabled="!donor"
                                                aria-label="Custom secondary colour">
                                        </label>

                                        <span class="swatch-value muted small">{{ colorDraft2 || "Follows primary" }}</span>
                                    </div>
                                </div>

                                <div class="settings-actions">
                                    <button class="button" type="button"
                                        :disabled="busy || !donor || !colorDraft || (colorDraft === savedColor && colorDraft2 === savedColor2)"
                                        @click="saveColor">
                                        Save colours
                                    </button>
                                    <button class="button button-ghost" type="button"
                                        :disabled="busy || colorMatching || !donor || !backgroundPath"
                                        :title="backgroundPath ? '' : 'Upload a background first'"
                                        @click="matchBackground">
                                        {{ colorMatching ? "Reading background…" : "Match background style" }}
                                    </button>
                                    <button class="button button-ghost" type="button"
                                        :disabled="busy || !donor || (!savedColor && !savedColor2)" @click="resetColor">
                                        Reset to default
                                    </button>
                                </div>
                            </div>

                            <hr class="settings-split">

                            <form class="stack" @submit.prevent="saveBadge">
                                <input ref="badgeInput" class="avatar-input" type="file" hidden
                                    accept="image/png,image/jpeg" @change="openBadgeEditor">

                                <label class="field">
                                    <span class="field-label">Badge</span>
                                    <input class="filter-input" type="text" v-model="badge.custom_badge_name"
                                        :disabled="!donor" maxlength="16" placeholder="Badge name">
                                    <span class="field-hint muted small">
                                        Name and picture, shown next to your rank. PNG or JPEG, up to 2 MB.
                                    </span>
                                </label>

                                <div class="settings-actions">
                                    <span class="user-badge" v-if="badgeIcon" :title="badgeName">
                                        <img class="user-badge-icon" :src="badgeIconUrl" alt="">
                                        <span class="user-badge-name">{{ badgeName || "Badge" }}</span>
                                    </span>
                                    <button class="button button-ghost" type="button"
                                        :disabled="busy || badgeUploading || !donor" @click="chooseBadgeIcon">
                                        {{ badgeUploading ? "Uploading…" : (badgeIcon ? "Replace picture" : "Upload picture") }}
                                    </button>
                                </div>

                                <div class="settings-actions">
                                    <button class="button" type="submit"
                                        :disabled="busy || badgeUploading || !donor || !badgeIcon">
                                        Save badge
                                    </button>
                                    <button class="button button-ghost" type="button"
                                        :disabled="busy || badgeUploading || !donor || !hasBadge"
                                        @click="clearBadge">
                                        Remove badge
                                    </button>
                                </div>
                            </form>
                        </div>
                    </div>
                </div>
            </section>

            <section class="card settings-section">
                <div class="settings-about">
                    <h3>Email</h3>
                    <p class="muted small">Currently {{ info.email }}.</p>
                </div>

                <div class="settings-fields">
                    <form class="stack" @submit.prevent="save('email', email, 'Email changed.')">
                        <label class="field">
                            <span class="field-label">New email</span>
                            <input class="filter-input" type="email" v-model="email.email" required>
                        </label>

                        <label class="field">
                            <span class="field-label">Current password</span>
                            <input class="filter-input" type="password" v-model="email.current_password"
                                autocomplete="current-password" required>
                        </label>

                        <button class="button" type="submit" :disabled="busy">Change email</button>
                    </form>
                </div>
            </section>

            <settings-2fa-card :account-name="info ? info.name : ''"></settings-2fa-card>

            <section class="card settings-section">
                <div class="settings-about">
                    <h3>Password</h3>
                    <p class="muted small">
                        Changing it signs you out here and everywhere else, the game client
                        included.
                    </p>
                </div>

                <div class="settings-fields">
                    <form class="stack" @submit.prevent="changePassword">
                        <label class="field">
                            <span class="field-label">Current password</span>
                            <input class="filter-input" type="password" v-model="password.current_password"
                                autocomplete="current-password" required>
                        </label>

                        <label class="field">
                            <span class="field-label">New password</span>
                            <input class="filter-input" type="password" v-model="password.new_password"
                                autocomplete="new-password" required>
                        </label>

                        <label class="field">
                            <span class="field-label">Repeat new password</span>
                            <input class="filter-input" type="password" v-model="passwordRepeat"
                                autocomplete="new-password" required>
                        </label>

                        <button class="button" type="submit" :disabled="busy">Change password</button>
                    </form>
                </div>
            </section>

            <koneko-slot name="settings.bottom"></koneko-slot>

            <section class="card settings-section card-danger">
                <div class="settings-about">
                    <h3>Delete account</h3>
                    <p class="muted small">
                        Your scores, your profile and your name go with it, and none of it
                        can be brought back.
                    </p>
                </div>

                <div class="settings-fields">
                    <form class="stack" @submit.prevent="deleteAccount">
                        <label class="field">
                            <span class="field-label">Type your name to confirm</span>
                            <input class="filter-input" type="text" v-model="deleteName"
                                :placeholder="info.name">
                        </label>

                        <label class="field">
                            <span class="field-label">Current password</span>
                            <input class="filter-input" type="password" v-model="remove.current_password"
                                autocomplete="current-password" required>
                        </label>

                        <button class="button button-danger" type="submit"
                            :disabled="busy || deleteName !== info.name">
                            Delete my account
                        </button>
                    </form>
                </div>
            </section>
        </template>

        <koneko-slot name="page.bottom"></koneko-slot>
        <site-footer></site-footer>
    </div>
</template>

<script>
    /**
     * The own account. Everything on this page goes through this service rather
     * than straight to the API, because all of it needs the access token that
     * the session holds - the browser never has one.
     *
     * The API asks for the current password again on the email, password and
     * delete forms, so those three ask for it here too.
     */
    app.component("settings-view", {
        template: "#settings-view",
        data: () => ({
            loading: true,
            busy: false,
            error: "",
            notice: "",
            info: null,
            scope: "",
            modes: [0, 1, 2, 3, 4, 5, 6, 8],
            // The bits of the play style field, as the game client sends them.
            playStyles: [
                { bit: 1, label: "Mouse" },
                { bit: 2, label: "Tablet" },
                { bit: 4, label: "Keyboard" },
                { bit: 8, label: "Touchscreen" }
            ],
            styleBits: [],
            aboutFields: [
                { id: "location", label: "Location", placeholder: "Where you live" },
                { id: "interests", label: "Interests", placeholder: "What you like" },
                { id: "occupation", label: "Occupation", placeholder: "What you do" },
                { id: "discord", label: "Discord", placeholder: "Your name there" },
                { id: "twitter", label: "X (Twitter)", placeholder: "Your name there" },
                { id: "website", label: "Website", placeholder: "https://example.com" }
            ],
            profile: {
                userpage_content: "", location: "", interests: "", occupation: "", discord: "", twitter: "", website: "",
                preferred_mode: 0,
                play_style: 0
            },
            // Supporter perks: both live here rather than in game.
            username: { name: "", current_password: "" },
            badge: { custom_badge_name: "" },
            // The picture is not typed in: it is uploaded, and this is the path
            // the server gave back for it.
            badgeIcon: "",
            badgeVersion: 0,
            badgeUploading: false,
            // Same idea for the profile cover: uploaded, so the page only keeps
            // the path the server answered with.
            bannerPath: "",
            bannerVersion: 0,
            bannerUploading: false,
            // And the page background, which needs no crop: the browser only
            // scales it down, so it has no editor dialog of its own.
            backgroundPath: "",
            backgroundVersion: 0,
            backgroundUploading: false,
            // The accent colour: what the picker shows now, and what is stored.
            colorDraft: "",
            savedColor: "",
            colorDraft2: "",
            savedColor2: "",
            colorMatching: false,
            colorPresets: [
                { label: "Pink", value: "#ff4d8d" },
                { label: "Purple", value: "#8c66ff" },
                { label: "Blue", value: "#4da3ff" },
                { label: "Cyan", value: "#35d0c8" },
                { label: "Green", value: "#4ade80" },
                { label: "Yellow", value: "#facc15" },
                { label: "Orange", value: "#ff9f43" },
                { label: "Red", value: "#f05252" }
            ],
            email: { email: "", current_password: "" },
            password: { new_password: "", current_password: "" },
            passwordRepeat: "",
            remove: { current_password: "" },
            deleteName: "",
            avatarVersion: 0
        }),
        computed: {
            avatar() {
                const suffix = this.avatarVersion ? "?v=" + this.avatarVersion : "";
                return this.avatarOf(this.info.id) + suffix;
            },
            /**
             * Whether the supporter perks are open. The server answers this,
             * because donor_end is only one of the two ways to have it: the
             * permanent supporter bits count as well, and a page that only
             * looked at the timestamp told those accounts they had nothing.
             */
            donor() {
                // Any of the three is enough, and none of them is required: an
                // older API answer has no supporter flag at all, and an account
                // with the permanent bits has no donor_end. Reading only one of
                // them is exactly what used to call supporters non-supporters.
                if (this.info.supporter === true) return true;

                // SUPPORTER (1 << 4) and PREMIUM (1 << 5) of the privilege mask.
                if ((Number(this.info.priv || 0) & 48) !== 0) return true;

                return !!(this.info.donor_end && this.asDate(this.info.donor_end) > new Date());
            },
            silenced() {
                return this.info.silence_end && this.asDate(this.info.silence_end) > new Date();
            },
            hasBadge() {
                return !!(this.info.custom_badge_name || this.info.custom_badge_icon);
            },
            badgeName() {
                return (this.badge.custom_badge_name || "").trim();
            },
            // The path never changes when a picture is replaced, so the preview
            // gets a version of its own to stop the browser showing the old one.
            badgeIconUrl() {
                if (!this.badgeIcon) return "";

                return this.badgeVersion
                    ? this.badgeIcon + "?v=" + this.badgeVersion
                    : this.badgeIcon;
            },
            bannerUrl() {
                if (!this.bannerPath) return "";

                return this.bannerVersion
                    ? this.bannerPath + "?v=" + this.bannerVersion
                    : this.bannerPath;
            },
            backgroundUrl() {
                if (!this.backgroundPath) return "";

                return this.backgroundVersion
                    ? this.backgroundPath + "?v=" + this.backgroundVersion
                    : this.backgroundPath;
            }
        },
        methods: {
            chooseAvatar() {
                this.$refs.avatarInput.click();
            },
            openAvatarEditor(event) {
                this.openEditor(event, "avatar");
            },
            openBadgeEditor(event) {
                this.openEditor(event, "badge");
            },
            openBannerEditor(event) {
                this.openEditor(event, "banner");
            },
            /**
             * One cropper for both pictures. The target only decides how small a
             * source image may be, what the dialog says, and where the result is
             * posted, so a badge is chosen exactly the way an avatar is.
             */
            openEditor(event, target) {
                const file = event.target.files && event.target.files[0];
                event.target.value = "";
                if (!file || !this.$refs.cropDialog) return;
                this.$refs.cropDialog.open(file, target);
            },
            onCropError(message) {
                this.error = message || "The image could not be opened.";
            },
            onCropSaved(payload) {
                this.error = "";
                if (!payload) return;
                if (payload.target === "badge") {
                    this.badgeIcon = payload.path || this.badgeIcon;
                    this.badgeVersion = Date.now();
                    if (this.info) this.info.custom_badge_icon = this.badgeIcon;
                    this.notice = this.badgeName
                        ? "Picture uploaded."
                        : "Picture uploaded. Give the badge a name and save it.";
                } else if (payload.target === "banner") {
                    this.bannerPath = payload.path || this.bannerPath;
                    this.bannerVersion = Date.now();
                    if (this.info) this.info.custom_banner = this.bannerPath;
                    this.notice = "Banner uploaded.";
                } else {
                    this.avatarVersion = Date.now();
                    this.notice = "Profile picture saved.";
                }
            },
            async load() {
                try {
                    const answer = await this.session("GET", "/account/me");

                    this.info = (answer && answer.info) || null;
                    this.scope = (answer && answer.scope) || "";

                    if (this.info) {
                        this.profile.userpage_content = this.info.userpage_content || "";
                        this.aboutFields.forEach(entry => { this.profile[entry.id] = this.info[entry.id] || ""; });
                        this.profile.preferred_mode = this.info.preferred_mode || 0;
                        this.badge.custom_badge_name = this.info.custom_badge_name || "";
                        this.badgeIcon = this.info.custom_badge_icon || "";
                        this.bannerPath = this.info.custom_banner || "";
                        this.backgroundPath = this.info.custom_background || "";
                        this.savedColor = this.info.profile_color || "";
                        this.colorDraft = this.savedColor;
                        this.savedColor2 = this.info.profile_color_secondary || "";
                        this.colorDraft2 = this.savedColor2;
                        this.styleBits = this.playStyles
                            .filter(style => (this.info.play_style & style.bit) !== 0)
                            .map(style => style.bit);
                    }
                } catch (e) {
                    // 401 is not an error worth shouting about: it only means
                    // the session is gone, and the card below says so.
                    if (e && e.status !== 401) this.error = e.message;
                    } finally {
                        this.loading = false;
                        // The game client links to /home/account/edit#avatar, which
                        // is redirected here; the fragment survives the redirect.
                        if (this.info) this.$nextTick(this.jumpToAvatar);
                    }
                },
            jumpToAvatar() {
                if (window.location.hash !== "#avatar") return;

                const picker = this.$el.querySelector(".avatar-picker");
                if (!picker) return;

                picker.scrollIntoView({ block: "center", behavior: "smooth" });
                // Focused rather than clicked: browsers only open a file dialog
                // in response to a real gesture, so the button is offered instead.
                picker.focus();
            },
            async save(action, body, done) {
                if (this.busy) return;

                this.busy = true;
                this.error = "";
                this.notice = "";

                // Only the profile form owns the play style checkboxes; the badge
                // form posts to the same action but must not touch them.
                if (action === "update" && body === this.profile) {
                    body.play_style = this.styleBits.reduce((sum, bit) => sum + bit, 0);
                }

                try {
                    await this.session("POST", "/account/" + action, body);

                    this.notice = done;

                    return true;
                } catch (e) {
                    this.error = e.message;

                    return false;
                } finally {
                    this.busy = false;
                }
            },
            async changeUsername() {
                const name = this.username.name.trim();

                if (!name || !this.username.current_password) return;

                const ok = await this.save("name", {
                    name: name,
                    current_password: this.username.current_password
                }, "Username changed.");

                this.username.current_password = "";

                // The name is on every card of this page and in the navbar, so the
                // page is reloaded rather than patched in a dozen places.
                if (ok) window.location.reload();
            },
            chooseBadgeIcon() {
                this.$refs.badgeInput.click();
            },
            /**
             * Posts the selected region as the badge picture. The server decodes
             * and re-encodes it again, so this is only about not sending a 12
             * megapixel photo to have it shown at 16 pixels.
             */
            chooseBanner() {
                this.$refs.bannerInput.click();
            },
            chooseBackground() {
                this.$refs.backgroundInput.click();
            },
            /**
             * A background is not cropped, so the picked file goes straight from the
             * input to a canvas that fits it into 1920x1200 and re-encodes it as
             * JPEG. The server does the same again and is the one that decides; this
             * only keeps the upload small enough to be accepted.
             */
            async onBackgroundPicked(event) {
                const file = event.target.files && event.target.files[0];
                event.target.value = "";
                if (!file) return;

                if (!["image/png", "image/jpeg"].includes(file.type)) {
                    this.error = "Choose a PNG or JPEG image.";
                    return;
                }
                if (file.size > 25 * 1024 * 1024) {
                    this.error = "The source image may be at most 25 MB.";
                    return;
                }

                this.backgroundUploading = true;
                this.error = "";
                this.notice = "";

                const objectUrl = URL.createObjectURL(file);

                try {
                    const image = await new Promise((resolve, reject) => {
                        const img = new Image();
                        img.onload = () => resolve(img);
                        img.onerror = () => reject(new Error("That file could not be decoded as an image."));
                        img.src = objectUrl;
                    });

                    const width = image.naturalWidth;
                    const height = image.naturalHeight;

                    if (width < 320 || height < 320) {
                        throw new Error("Use an image that is at least 320px on each side.");
                    }
                    if (width > 8192 || height > 8192 || width * height > 40000000) {
                        throw new Error("Use an image up to 8192px on a side (40 megapixels max).");
                    }

                    const factor = Math.min(1, 1920 / width, 1200 / height);
                    const canvas = document.createElement("canvas");
                    canvas.width = Math.max(1, Math.round(width * factor));
                    canvas.height = Math.max(1, Math.round(height * factor));

                    const context = canvas.getContext("2d");
                    context.imageSmoothingEnabled = true;
                    context.imageSmoothingQuality = "high";
                    // JPEG has no transparency, so a PNG with holes is laid on the page colour.
                    context.fillStyle = "#0e0e10";
                    context.fillRect(0, 0, canvas.width, canvas.height);
                    context.drawImage(image, 0, 0, canvas.width, canvas.height);

                    let blob = null;
                    for (const quality of [0.88, 0.75, 0.6]) {
                        blob = await new Promise(resolve => canvas.toBlob(resolve, "image/jpeg", quality));
                        if (!blob) throw new Error("Could not prepare the image.");
                        if (blob.size <= 3.8 * 1024 * 1024) break;
                    }
                    if (blob.size > 3.8 * 1024 * 1024) {
                        throw new Error("The image is still too large (4 MB maximum) after scaling.");
                    }

                    const response = await fetch("/account/background", {
                        method: "POST",
                        headers: { "Accept": "application/json", "Content-Type": "image/jpeg" },
                        credentials: "same-origin",
                        body: blob
                    });

                    let answer = null;
                    try { answer = await response.json(); } catch (ignored) {}

                    if (!response.ok) {
                        throw new Error((answer && (answer.status || answer.error_description))
                            || "The background could not be uploaded.");
                    }

                    this.backgroundPath = (answer && answer.custom_background) || this.backgroundPath;
                    this.backgroundVersion = Date.now();
                    this.info.custom_background = this.backgroundPath;
                    this.notice = "Background uploaded.";
                } catch (e) {
                    this.error = e.message || "The background could not be uploaded.";
                } finally {
                    URL.revokeObjectURL(objectUrl);
                    this.backgroundUploading = false;
                }
            },
            async saveColor() {
                const color = (this.colorDraft || "").toLowerCase();
                const second = (this.colorDraft2 || "").toLowerCase();

                if (!/^#[0-9a-f]{6}$/.test(color)) {
                    this.error = "Pick a primary colour first.";
                    return false;
                }

                const ok = await this.save("update", {
                    profile_color: color,
                    profile_color_secondary: /^#[0-9a-f]{6}$/.test(second) ? second : null
                }, "Colour scheme saved.");

                if (ok) {
                    this.savedColor = color;
                    this.colorDraft = color;
                    this.savedColor2 = /^#[0-9a-f]{6}$/.test(second) ? second : "";
                    this.colorDraft2 = this.savedColor2;
                    this.info.profile_color = color;
                    this.info.profile_color_secondary = this.savedColor2 || null;
                }

                return ok;
            },
            async resetColor() {
                const ok = await this.save("update",
                    { profile_color: null, profile_color_secondary: null }, "Colour scheme reset.");

                if (ok) {
                    this.savedColor = "";
                    this.colorDraft = "";
                    this.savedColor2 = "";
                    this.colorDraft2 = "";
                    this.info.profile_color = null;
                    this.info.profile_color_secondary = null;
                }
            },
            /**
             * Reads the background picture and picks both colours out of it: the
             * primary one is the most common vivid hue, the secondary one the next
             * hue that is clearly different (or a neighbouring hue when the picture
             * has only one). Both are then saved like any other colour.
             */
            async matchBackground() {
                if (!this.backgroundUrl) return;

                this.colorMatching = true;
                this.error = "";
                this.notice = "";

                try {
                    const image = await new Promise((resolve, reject) => {
                        const img = new Image();
                        img.onload = () => resolve(img);
                        img.onerror = () => reject(new Error("The background could not be read."));
                        img.src = this.backgroundPath + "?m=" + Date.now();
                    });

                    const canvas = document.createElement("canvas");
                    canvas.width = 64;
                    canvas.height = Math.max(1, Math.round(64 * image.naturalHeight / image.naturalWidth));

                    const context = canvas.getContext("2d", { willReadFrequently: true });
                    context.drawImage(image, 0, 0, canvas.width, canvas.height);

                    const picked = this.pickColors(context.getImageData(0, 0, canvas.width, canvas.height).data);
                    this.colorDraft = picked.primary;
                    this.colorDraft2 = picked.secondary;

                    if (await this.saveColor()) {
                        this.notice = "Colours matched to your background.";
                    }
                } catch (e) {
                    this.error = e.message || "The background could not be read.";
                } finally {
                    this.colorMatching = false;
                }
            },
            /** {primary, secondary} as #rrggbb, taken from RGBA pixel data. */
            pickColors(data) {
                const bins = 24;
                const weight = new Array(bins).fill(0);
                const sums = Array.from({ length: bins }, () => [0, 0, 0]);
                const avg = [0, 0, 0];
                let count = 0;

                for (let i = 0; i < data.length; i += 4) {
                    if (data[i + 3] < 128) continue;

                    const r = data[i] / 255, g = data[i + 1] / 255, b = data[i + 2] / 255;
                    const max = Math.max(r, g, b), min = Math.min(r, g, b);
                    const d = max - min;

                    avg[0] += r; avg[1] += g; avg[2] += b; count++;

                    if (max < 0.12 || d < 0.08) continue;

                    let h;
                    if (max === r) h = ((g - b) / d + 6) % 6;
                    else if (max === g) h = (b - r) / d + 2;
                    else h = (r - g) / d + 4;

                    const w = d;
                    const bin = Math.min(bins - 1, Math.floor(h / 6 * bins));

                    weight[bin] += w;
                    sums[bin][0] += r * w; sums[bin][1] += g * w; sums[bin][2] += b * w;
                }

                let best = -1;
                for (let k = 0; k < bins; k++) {
                    if (weight[k] > 0 && (best < 0 || weight[k] > weight[best])) best = k;
                }

                // The next hue that is at least 60 degrees away and carries a fair share.
                let second = -1;
                if (best >= 0) {
                    for (let k = 0; k < bins; k++) {
                        const gap = Math.min((k - best + bins) % bins, (best - k + bins) % bins);
                        if (gap >= 4 && weight[k] >= weight[best] * 0.15
                            && (second < 0 || weight[k] > weight[second])) second = k;
                    }
                }

                const vivid = best >= 0 && weight[best] > 0.5;
                const mean = count > 0 ? avg.map(v => v / count) : [0.55, 0.4, 1];
                const rgbOf = k => sums[k].map(v => v / weight[k]);

                const primaryRgb = vivid ? rgbOf(best) : mean;
                const primary = this.toAccent(primaryRgb, vivid, 0);
                // No second hue in the picture: a neighbour of the first one reads as a
                // matching pair instead of a random one.
                const secondary = second >= 0
                    ? this.toAccent(rgbOf(second), true, 0)
                    : this.toAccent(primaryRgb, vivid, 40);

                return { primary: primary, secondary: secondary };
            },
            /** RGB 0..1 into a readable accent #rrggbb, optionally turning the hue by some degrees. */
            toAccent(rgb, vivid, turn) {
                const max = Math.max(...rgb), min = Math.min(...rgb);
                let l = (max + min) / 2, h = 0, s = 0;
                if (max !== min) {
                    const d = max - min;
                    s = l > 0.5 ? d / (2 - max - min) : d / (max + min);
                    if (max === rgb[0]) h = ((rgb[1] - rgb[2]) / d + 6) % 6;
                    else if (max === rgb[1]) h = (rgb[2] - rgb[0]) / d + 2;
                    else h = (rgb[0] - rgb[1]) / d + 4;
                    h /= 6;
                }

                h = (h + turn / 360 + 1) % 1;
                s = vivid ? Math.max(0.55, Math.min(0.95, s)) : Math.min(0.5, s);
                l = Math.max(0.58, Math.min(0.7, l));

                const hue = (p, q, t) => {
                    if (t < 0) t += 1;
                    if (t > 1) t -= 1;
                    if (t < 1 / 6) return p + (q - p) * 6 * t;
                    if (t < 1 / 2) return q;
                    if (t < 2 / 3) return p + (q - p) * (2 / 3 - t) * 6;
                    return p;
                };
                const q = l < 0.5 ? l * (1 + s) : l + s - l * s;
                const p = 2 * l - q;
                const out = [hue(p, q, h + 1 / 3), hue(p, q, h), hue(p, q, h - 1 / 3)];

                return "#" + out.map(v => Math.round(v * 255).toString(16).padStart(2, "0")).join("");
            },
            /** Clearing it is a normal profile update; only uploading needs the file route. */
            async clearBackground() {
                const ok = await this.save("update", { custom_background: null }, "Background removed.");

                if (ok) {
                    this.backgroundPath = "";
                    this.backgroundVersion = 0;
                    this.info.custom_background = null;
                }
            },
            /** Clearing it is a normal profile update; only uploading needs the file route. */
            async clearBanner() {
                const ok = await this.save("update", { custom_banner: null }, "Banner removed.");

                if (ok) {
                    this.bannerPath = "";
                    this.bannerVersion = 0;
                    this.info.custom_banner = null;
                }
            },
            async saveBadge() {
                const name = this.badgeName;

                if (!this.badgeIcon) {
                    this.error = "Upload a picture for the badge first.";

                    return;
                }

                if (!name) {
                    this.error = "A badge needs a name.";

                    return;
                }

                const ok = await this.save("update", {
                    custom_badge_name: name,
                    custom_badge_icon: this.badgeIcon
                }, "Badge saved.");

                if (ok) {
                    this.info.custom_badge_name = name;
                    this.info.custom_badge_icon = this.badgeIcon;
                }
            },
            async clearBadge() {
                const ok = await this.save("update", {
                    custom_badge_name: null,
                    custom_badge_icon: null
                }, "Badge removed.");

                if (ok) {
                    this.badge.custom_badge_name = "";
                    this.badgeIcon = "";
                    this.info.custom_badge_name = null;
                    this.info.custom_badge_icon = null;
                }
            },
            /**
             * Reads whether an authenticator is set up. Failures are swallowed: a session that
             * has expired is already reported by the card above, and this section simply shows
             * its "off" state rather than a second copy of the same complaint.
             */
            async changePassword() {
                if (this.password.new_password !== this.passwordRepeat) {
                    this.error = "The two new passwords are not the same.";

                    return;
                }

                const ok = await this.save("password", this.password, "Password changed.");

                // The session is gone on the server the moment this succeeds,
                // so the browser is sent to the login page rather than left on
                // a page whose every button would now fail.
                if (ok) window.location.href = "/login";
            },
            async deleteAccount() {
                if (this.deleteName !== this.info.name) return;

                const ok = await this.save("delete", this.remove, "Account deleted.");

                if (ok) window.location.href = "/";
            }
        },
        created() {
            this.setTitle("Settings");
            this.load();
        }
    });
</script>
