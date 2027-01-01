<template id="admin-settings-view">
    <div class="admin-page">
        <header class="admin-head">
            <h1>Settings</h1>
            <p class="muted">What the website and the servers do. A value saved here wins over the one in <code>.env</code>.</p>
        </header>

        <section class="card" v-if="!game">
            <load-state :loading="loading" :failed="failed" :rows="6" @retry="load"></load-state>
        </section>

        <form v-else class="admin-page" @submit.prevent="save">
            <div class="segments" ref="tabs" role="tablist" aria-label="Server">
                <button v-for="entry in tabs" :key="entry.id" type="button" role="tab" :id="'tab-' + entry.id"
                    :aria-selected="tab === entry.id ? 'true' : 'false'" aria-controls="settings-panel"
                    @click="tab = entry.id">{{ entry.label }}</button>
            </div>

            <div id="settings-panel" class="admin-page" role="tabpanel" :aria-labelledby="'tab-' + tab">
                <template v-if="tab === 'frontend'">
                    <section class="card settings-group">
                        <h2>Who sees which page</h2>
                        <p class="muted small">A hidden page also loses its links. The public API of bancho.jar keeps answering.</p>
                        <label class="page-access" v-for="page in pages" :key="page.path">
                            <span>{{ page.label }} <code>{{ page.path }}</code></span>
                            <select-box><select v-model="site.frontend.pages[page.path]">
                                <option v-for="choice in audiences" :key="choice.id" :value="choice.id"
                                    :disabled="choice.id === 'nobody' && page.path === '/u'">{{ choice.label }}</option>
                            </select></select-box>
                        </label>
                    </section>

                    <section class="card settings-group">
                        <h2>Front page</h2>
                        <template v-for="part in parts" :key="part.id">
                            <switch-row v-model="site.home[part.id]" :label="part.label"></switch-row>
                            <div class="settings-pair" v-if="part.size && site.home[part.id]">
                                <label class="field">
                                    <span class="field-label">Rows</span>
                                    <input class="filter-input" type="number" min="1" max="50" required v-model.number="site.home[part.size]">
                                </label>
                                <label class="field" v-if="part.id === 'show_leaderboard'">
                                    <span class="field-label">Game mode</span>
                                    <select-box><select v-model.number="site.home.leaderboard_mode">
                                        <option v-for="mode in modes" :key="mode.id" :value="mode.id">{{ mode.label }}</option>
                                    </select></select-box>
                                </label>
                            </div>
                        </template>
                    </section>

                    <section class="card settings-group">
                        <h2>On the whole website</h2>
                        <switch-row v-model="site.server.registration" label="Sign up on the website"
                            hint="Off hides the form and every link to it. The form in the game is under Both servers."></switch-row>
                        <switch-row v-if="$koneko.lazerEnabled" v-model="site.frontend.comments" label="Comments and discussions"
                            hint="Under beatmaps and news. osu!(lazer) keeps its own comments."></switch-row>
                        <switch-row v-model="site.frontend.special_modes" label="Relax and Autopilot"
                            hint="Off hides the two from rankings, profiles and score lists. Scores are still kept."></switch-row>
                        <switch-row v-model="site.frontend.search_engines" label="Search engines may list the website"
                            hint="Off asks Google and others to leave it out."></switch-row>
                        <switch-row v-model="site.frontend.local_files" label="Load fonts and icons through this server"
                            hint="Google, Cloudflare and the other font hosts then never see your visitors. Recommended in the EU."></switch-row>
                    </section>
                </template>

                <template v-else-if="tab === 'both'">
                    <section class="card settings-group">
                        <h2>Main menu backgrounds</h2>
                        <p class="muted small">Pictures behind the main menu, in osu!(stable) and osu!(lazer).
                            {{ game.seasonalBackgrounds.length ? "" : "There are none, so the game shows its own." }}</p>
                        <admin-picture-field v-for="(address, index) in game.seasonalBackgrounds" :key="index" absolute
                            v-model="game.seasonalBackgrounds[index]" :label="'Background ' + (index + 1)"></admin-picture-field>
                        <div>
                            <button class="button button-ghost button-small" type="button" @click="game.seasonalBackgrounds.push('')"
                                :disabled="game.seasonalBackgrounds.length >= 20"><i class="fas fa-plus" aria-hidden="true"></i> Add a background</button>
                        </div>
                    </section>

                    <section class="card settings-group">
                        <h2>New accounts</h2>
                        <switch-row v-model="game.both.registration" label="Sign up in the game"
                            hint="In osu!(stable) and osu!(lazer). It has no captcha. The form on the website is under Frontend."></switch-row>
                    </section>

                    <section class="card settings-group">
                        <h2>Beatmap downloads in the game</h2>
                        <switch-row v-model="game.both.supporterDirect" label="Only for supporters"
                            hint="In osu!(stable) the search is only for them too."></switch-row>
                        <label class="field">
                            <span class="field-label">Download address</span>
                            <input class="filter-input" type="url" v-model.trim="game.both.directDownload" maxlength="300" placeholder="https://">
                        </label>
                        <p class="muted small">The number of the beatmap set is added at the end. The search address is different in the two games,
                            so it is under bancho.jar and lazer.jar.</p>
                    </section>

                    <section class="card settings-group">
                        <h2>Beatmap submission</h2>
                        <switch-row v-model="game.both.beatmapSubmission" label="Players can upload beatmaps"
                            hint="From the editor of osu!(stable) and osu!(lazer)."></switch-row>
                        <div class="settings-pair" v-if="game.both.beatmapSubmission">
                            <label class="field">
                                <span class="field-label">Pending beatmaps per mapper</span>
                                <input class="filter-input" type="number" min="0" max="1000" required v-model.number="game.both.maxPendingSets">
                            </label>
                            <label class="field">
                                <span class="field-label">Largest upload in MB</span>
                                <input class="filter-input" type="number" min="1" max="500" required v-model.number="game.both.maxUploadMb">
                            </label>
                        </div>
                        <p class="muted small" v-if="game.both.beatmapSubmission">A larger upload than before works after a restart of bancho.jar.</p>
                    </section>

                    <section class="card settings-group">
                        <h2>Removed scores</h2>
                        <label class="field">
                            <span class="field-label">Days a wipe or a deleted score can be restored</span>
                            <input class="filter-input" type="number" min="1" max="3650" required v-model.number="game.scoreRestoreDays">
                        </label>
                        <p class="muted small">For scores of osu!(stable) and osu!(lazer). After that they are deleted for good. A lower number also counts for what
                            is already removed.</p>
                    </section>
                </template>

                <template v-else-if="tab === 'stable'">
                    <section class="card settings-group">
                        <h2>osu! versions</h2>
                        <switch-row v-model="onlyRecent" label="Only let in recent versions"
                            hint="Off lets in every osu!(stable), however old it is."></switch-row>
                        <template v-if="onlyRecent">
                            <label class="field">
                                <span class="field-label">Days behind the newest osu!</span>
                                <input class="filter-input" type="number" min="1" max="3650" required v-model.number="game.stable.maxClientAgeDays">
                            </label>
                            <p class="muted small">osu! gets no updates while it is connected to this server. Players with an older version read
                                that they have to start it once without <code>-devserver</code>.</p>
                        </template>
                    </section>

                    <section class="card settings-group">
                        <h2>At login</h2>
                        <switch-row v-model="game.welcomeMessage.botEnabled" label="Message from the bot"></switch-row>
                        <input class="filter-input" type="text" aria-label="Text of the message" v-model="game.welcomeMessage.botMessage"
                            maxlength="500" v-if="game.welcomeMessage.botEnabled">
                        <switch-row v-model="game.welcomeMessage.notificationEnabled" label="Notification"></switch-row>
                        <textarea class="filter-input" rows="2" aria-label="Text of the notification" maxlength="500"
                            v-model="game.welcomeMessage.notificationMessage" v-if="game.welcomeMessage.notificationEnabled"></textarea>
                        <p class="muted small"><code>%version%</code> becomes the version of bancho.jar.</p>
                    </section>

                    <section class="card settings-group">
                        <h2>Picture on the main menu</h2>
                        <admin-picture-field v-model="game.menuIcon.imageUrl" label="Picture" absolute></admin-picture-field>
                        <label class="field">
                            <span class="field-label">Page it opens</span>
                            <input class="filter-input" type="url" v-model.trim="game.menuIcon.outlink" maxlength="300" placeholder="https://">
                        </label>
                    </section>

                    <section class="card settings-group">
                        <h2>What the bot is doing</h2>
                        <p class="muted small">One of these is shown on its user panel, another one each minute.</p>
                        <div class="settings-status" v-for="(status, index) in game.botStatuses" :key="index">
                            <select-box><select v-model="status.actionStatus" :aria-label="'Activity ' + (index + 1)">
                                <option v-for="kind in activities" :key="kind.id" :value="kind.id">{{ kind.label }}</option>
                            </select></select-box>
                            <input class="filter-input" type="text" v-model="status.details" maxlength="80" required
                                :aria-label="'Text ' + (index + 1)">
                            <button class="button button-ghost button-small" type="button" :aria-label="'Remove text ' + (index + 1)"
                                @click="game.botStatuses.splice(index, 1)"><i class="fas fa-times" aria-hidden="true"></i></button>
                        </div>
                        <div>
                            <button class="button button-ghost button-small" type="button" :disabled="game.botStatuses.length >= 30"
                                @click="game.botStatuses.push({ actionStatus: 'WATCHING', details: '' })"><i
                                class="fas fa-plus" aria-hidden="true"></i> Add a text</button>
                        </div>
                    </section>

                    <section class="card settings-group">
                        <h2>Beatmap search in the game</h2>
                        <label class="field">
                            <span class="field-label">Search address</span>
                            <input class="filter-input" type="url" v-model.trim="game.stable.directSearch" maxlength="300" placeholder="https://">
                        </label>
                    </section>

                    <section class="card settings-group">
                        <h2>Chat</h2>
                        <switch-row v-model="game.stable.irc" label="Chat with an IRC program"
                            hint="Switching it off disconnects everybody who uses one."></switch-row>
                        <switch-row v-model="game.stable.helpByMessage" label="Answer !help in a private message"
                            hint="Keeps the long list out of the channels."></switch-row>
                    </section>
                </template>

                <admin-mail-settings v-else-if="tab === 'mail'" v-model="mail"></admin-mail-settings>

                <template v-else>
                    <section class="card settings-group">
                        <h2>Who can log in</h2>
                        <label class="field">
                            <span class="field-label">Game client</span>
                            <select-box><select v-model="game.lazer.clientMode">
                                <option value="">As set in the .env of lazer.jar</option>
                                <option value="nonstrict">Every client</option>
                                <option value="strict">Only the client with the anticheat</option>
                            </select></select-box>
                        </label>
                        <p class="muted small">Takes effect after a restart of lazer.jar.</p>
                        <label class="field">
                            <span class="field-label">Oldest version</span>
                            <input class="filter-input" type="text" v-model.trim="game.lazer.oldestVersion" maxlength="9" pattern="20\d\d\.\d{3,4}"
                                placeholder="Every version" title="Like 2026.818">
                        </label>
                        <p class="muted small">Like 2026.818. Whoever has an older osu!(lazer) reads at login that they have to update.</p>
                        <p class="form-note is-warning" v-if="game.lazer.clientMode === 'strict'">Needs the anticheat plugin. Without it
                            nobody can log in with osu!(lazer).</p>
                    </section>

                    <section class="card settings-group">
                        <h2>Beatmap search in the game</h2>
                        <label class="field">
                            <span class="field-label">Search address</span>
                            <input class="filter-input" type="url" v-model.trim="game.lazer.directSearch" maxlength="300"
                                placeholder="As set in the .env of lazer.jar">
                        </label>
                        <p class="muted small">lazer.jar picks up changes within half a minute.</p>
                    </section>
                </template>
            </div>

            <div class="card site-save">
                <button class="button" type="submit" :disabled="busy">{{ busy ? "Saving..." : "Save" }}</button>
                <p class="error" v-if="error" role="alert">{{ error }}</p>
                <p class="muted" v-else-if="saved" role="status">Saved.</p>
            </div>
        </form>
    </div>
</template>

<script>
    /** What the website, bancho.jar and lazer.jar do. How things look is on admin-site-view. */
    app.component("admin-settings-view", {
        template: "#admin-settings-view",
        data: () => ({
            loading: true, failed: "", busy: false, error: "", saved: false,
            site: null, game: null, pages: [],
            // Null for administrators: only developers may change the mail server.
            mail: null, savedMail: "",
            tab: "frontend",
            servers: [
                { id: "frontend", label: "Frontend" },
                { id: "both", label: "Both servers" },
                { id: "stable", label: "bancho.jar" },
                { id: "lazer", label: "lazer.jar" }
            ],
            audiences: [
                { id: "everyone", label: "Everyone" },
                { id: "members_link", label: "Everyone, link only when logged in" },
                { id: "members", label: "Only when logged in" },
                { id: "nobody", label: "Nobody" }
            ],
            parts: [
                { id: "show_stats", label: "Numbers of players, beatmaps and scores" },
                { id: "show_leaderboard", label: "Top players", size: "leaderboard_size" },
                { id: "show_new_players", label: "New players", size: "new_players_size" },
                { id: "show_top_scores", label: "Best scores", size: "top_scores_size" },
                { id: "show_best_replay", label: "Video of the best score" },
                { id: "show_connect_guide", label: "How to connect" }
            ],
            modes: [
                { id: 0, label: "osu!" }, { id: 1, label: "osu!taiko" }, { id: 2, label: "osu!catch" }, { id: 3, label: "osu!mania" },
                { id: 4, label: "osu! Relax" }, { id: 5, label: "osu!taiko Relax" }, { id: 6, label: "osu!catch Relax" },
                { id: 8, label: "osu! Autopilot" }
            ],
            activities: [
                { id: "WATCHING", label: "Watching" }, { id: "EDITING", label: "Editing" },
                { id: "TESTING", label: "Testing" }, { id: "SUBMITTING", label: "Submitting" }
            ]
        }),
        computed: {
            onlyRecent: {
                // An empty field is still "on", otherwise it would vanish while somebody types.
                get() { return this.game.stable.maxClientAgeDays !== 0; },
                set(on) { this.game.stable.maxClientAgeDays = on ? 90 : 0; }
            },
            tabs() {
                return this.mail ? [...this.servers, { id: "mail", label: "Emails" }] : this.servers;
            }
        },
        methods: {
            /** A phone does not show every tab at once. */
            showTab() {
                this.$nextTick(() => {
                    const row = this.$refs.tabs;

                    this.centreTab(row, row && row.querySelector('[aria-selected="true"]'));
                });
            },
            async loadMail() {
                try {
                    this.mail = { ...await this.session("GET", "/admin/api/mail"), password: "" };
                    this.savedMail = JSON.stringify(this.mail);
                } catch (e) {
                    if (e.status !== 403) throw e;
                }
            },
            async load() {
                this.loading = true;
                this.failed = "";

                try {
                    const [answer] = await Promise.all([this.session("GET", "/admin/api/site"), this.loadMail()]);

                    this.site = answer.site;
                    this.pages = answer.pages;
                    this.pages.forEach(page => {
                        if (!this.site.frontend.pages[page.path]) this.site.frontend.pages[page.path] = "everyone";
                    });
                    this.game = answer.game;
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
                this.game.seasonalBackgrounds = this.game.seasonalBackgrounds.filter(address => address);

                // Only what is on this page: the rest may have been changed on the other one meanwhile.
                const home = { leaderboard_mode: this.site.home.leaderboard_mode };

                this.parts.forEach(part => {
                    home[part.id] = this.site.home[part.id];
                    if (part.size) home[part.size] = this.site.home[part.size];
                });

                try {
                    await this.session("POST", "/admin/api/site", {
                        site: { server: { registration: this.site.server.registration }, home, frontend: this.site.frontend },
                        game: this.game
                    });
                    if (this.mail && JSON.stringify(this.mail) !== this.savedMail) {
                        await this.session("POST", "/admin/api/mail", this.mail);
                        await this.loadMail();
                    }
                    this.saved = true;
                } catch (e) {
                    this.error = e.message;
                } finally {
                    this.busy = false;
                }
            }
        },
        watch: {
            tab() {
                this.showTab();
            },
            game() {
                this.showTab();
            }
        },
        created() {
            this.setTitle("Settings");
            // Other pages link to one of the tabs, like /admin/settings#lazer.
            const linked = window.location.hash.substring(1);
            if (this.servers.some(server => server.id === linked)) this.tab = linked;
            this.load();
        }
    });
</script>
