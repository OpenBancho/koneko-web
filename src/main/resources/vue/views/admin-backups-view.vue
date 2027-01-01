<template id="admin-backups-view">
    <div class="admin-page">
        <header class="admin-head">
            <h1>Backups</h1>
            <p class="muted">The database, the files and the settings of this server.</p>
        </header>

        <section class="card" v-if="!form && !(status && !status.running)">
            <load-state :loading="loading" :failed="failed" :rows="6" @retry="load"></load-state>
        </section>

        <p class="form-note is-warning" v-if="status && !status.running" role="alert">The backup service does not answer, so nothing is saved.
            Start it on the server with <code>docker compose up -d backup backup-files</code>.</p>

        <template v-if="form">
            <section class="card pp-recalculation">
                <h2>Now</h2>
                <p class="error" v-if="status.notes.error" role="alert">{{ status.notes.error }}.
                    {{ status.retry ? "The next try is " + fmtDateTime(status.retry) + "." : "" }}</p>
                <dl class="service-facts">
                    <div v-for="fact in facts" :key="fact.label">
                        <dt>{{ fact.label }}</dt>
                        <dd>{{ fact.value }}</dd>
                    </div>
                </dl>
                <p class="error" v-if="status.notes.check_error" role="alert">The check failed: {{ status.notes.check_error }}.</p>
                <p class="form-note is-warning" v-if="!status.settings.enabled">All backups are on the disk of this server. If it breaks, they are
                    lost with everything else.</p>
                <div class="pp-actions">
                    <button class="button" type="button" :disabled="!idle" @click="ask('run')">Back up now</button>
                    <button class="button button-ghost" type="button" :disabled="!idle || !status.notes.last_here && !status.notes.last_there"
                        @click="ask('check')">Check the newest backup</button>
                </div>
                <p class="muted small">The check reads part of the newest backup again and unpacks its database.</p>
                <p class="error" v-if="asked && error" role="alert">{{ error }}</p>
            </section>

            <form class="admin-page" @submit.prevent="save">
                <section class="card settings-group">
                    <h2>Another place</h2>
                    <switch-row v-model="form.enabled" label="Also keep the backups somewhere else"
                        hint="They are encrypted here first. Whoever runs the other place cannot read them."></switch-row>

                    <template v-if="form.enabled">
                        <label class="field">
                            <span class="field-label">Kind</span>
                            <select-box><select v-model="form.kind">
                                <option value="s3">S3 storage: Cloudflare R2, Backblaze B2, AWS and others</option>
                                <option value="sftp">Another server or a storage box, with SFTP</option>
                                <option value="rest">A REST server of restic</option>
                            </select></select-box>
                        </label>

                        <template v-if="form.kind === 's3'">
                            <label class="field">
                                <span class="field-label">Address</span>
                                <input class="filter-input" type="url" v-model.trim="form.endpoint" maxlength="260" required
                                    placeholder="https://<account>.r2.cloudflarestorage.com">
                            </label>
                            <div class="settings-pair">
                                <label class="field">
                                    <span class="field-label">Bucket</span>
                                    <input class="filter-input" type="text" v-model.trim="form.bucket" maxlength="63" required
                                        autocapitalize="none" spellcheck="false">
                                </label>
                                <label class="field">
                                    <span class="field-label">Region</span>
                                    <input class="filter-input" type="text" v-model.trim="form.region" maxlength="50" placeholder="Automatic"
                                        autocapitalize="none" spellcheck="false">
                                </label>
                            </div>
                            <div class="settings-pair">
                                <label class="field">
                                    <span class="field-label">Key ID</span>
                                    <input class="filter-input" type="text" v-model.trim="form.key" maxlength="300" required autocomplete="off"
                                        autocapitalize="none" spellcheck="false">
                                </label>
                                <label class="field">
                                    <span class="field-label">Secret key</span>
                                    <input class="filter-input" type="password" v-model="form.secret" maxlength="500" autocomplete="new-password"
                                        :required="!keepsSecret" :placeholder="keepsSecret ? 'Saved, leave empty to keep it' : ''">
                                </label>
                            </div>
                            <p class="muted small">Make a private bucket and a key that may read, write and delete in this bucket only.</p>
                        </template>

                        <template v-else-if="form.kind === 'sftp'">
                            <div class="settings-pair">
                                <label class="field">
                                    <span class="field-label">Server</span>
                                    <input class="filter-input" type="text" v-model.trim="form.host" maxlength="253" required
                                        placeholder="backup.example.com" autocapitalize="none" spellcheck="false">
                                </label>
                                <label class="field">
                                    <span class="field-label">Port</span>
                                    <input class="filter-input" type="number" min="1" max="65535" required v-model.number="form.port">
                                </label>
                            </div>
                            <label class="field">
                                <span class="field-label">User</span>
                                <input class="filter-input" type="text" v-model.trim="form.user" maxlength="100" required autocomplete="off"
                                    autocapitalize="none" spellcheck="false">
                            </label>
                            <label class="field">
                                <span class="field-label">Key of this server</span>
                                <textarea class="filter-input" rows="3" readonly :value="status.ssh_key" @focus="$event.target.select()"></textarea>
                            </label>
                            <p class="muted small">Add this line to <code>~/.ssh/authorized_keys</code> of that user first. It is not secret.</p>
                            <p class="muted small" v-if="status.host_key && status.settings.enabled">The server that answered has the key
                                <code>{{ status.host_key }}</code>. Backups stop if it ever changes.</p>
                        </template>

                        <template v-else>
                            <label class="field">
                                <span class="field-label">Address</span>
                                <input class="filter-input" type="url" v-model.trim="form.url" maxlength="300" required
                                    placeholder="https://backup.example.com">
                            </label>
                            <div class="settings-pair">
                                <label class="field">
                                    <span class="field-label">User</span>
                                    <input class="filter-input" type="text" v-model.trim="form.login" maxlength="300" autocomplete="off"
                                        autocapitalize="none" spellcheck="false">
                                </label>
                                <label class="field">
                                    <span class="field-label">Password of the user</span>
                                    <input class="filter-input" type="password" v-model="form.secret" maxlength="500" autocomplete="new-password"
                                        :placeholder="keepsSecret ? 'Saved, leave empty to keep it' : ''">
                                </label>
                            </div>
                        </template>

                        <p class="form-note is-warning" v-if="unprotected">The address starts with http://, so the key can be read on the way.
                            Only use this in your own network.</p>

                        <div class="settings-pair">
                            <label class="field">
                                <span class="field-label">Folder there</span>
                                <input class="filter-input" type="text" v-model.trim="form.path" maxlength="200" :required="form.kind === 'sftp'"
                                    autocapitalize="none" spellcheck="false">
                            </label>
                            <label class="field">
                                <span class="field-label">Upload limit in KiB/s, 0 for none</span>
                                <input class="filter-input" type="number" min="0" max="10000000" required v-model.number="form.limit">
                            </label>
                        </div>
                        <switch-row v-model="form.here" label="Keep them on this disk as well"
                            hint="Faster to restore from. The database dumps are kept here in any case."></switch-row>
                    </template>
                </section>

                <section class="card settings-group" v-if="form.enabled">
                    <h2>Password of the backups</h2>
                    <p class="muted small">Encrypts what goes to the other place. {{ status.has_password ? "One is saved. Leave this empty to keep it."
                        : "Without it nobody can open the backups, not even you, and it is never shown here again." }}</p>
                    <label class="field">
                        <span class="field-label">Password</span>
                        <input class="filter-input" :type="generated ? 'text' : 'password'" v-model="form.password" minlength="12" maxlength="500"
                            autocomplete="new-password" spellcheck="false" :required="!status.has_password" @input="generated = false"
                            :placeholder="status.has_password ? 'Saved' : 'At least 12 characters'">
                    </label>
                    <div>
                        <button class="button button-ghost" type="button" @click="generate">Make one up</button>
                    </div>
                    <switch-row v-if="form.password" v-model="written" label="I have kept this password somewhere else"
                        hint="In a password manager or on paper, not on this server."></switch-row>
                </section>

                <section class="card settings-group">
                    <h2>When and how many</h2>
                    <div class="settings-pair">
                        <label class="field">
                            <span class="field-label">How often</span>
                            <select-box><select v-model.number="form.every">
                                <option v-for="hours in [1, 2, 3, 4, 6, 8, 12, 24]" :key="hours" :value="hours">{{ hours === 24 ? "Once a day"
                                    : hours === 1 ? "Every hour" : "Every " + hours + " hours" }}</option>
                            </select></select-box>
                        </label>
                        <label class="field" v-if="form.every > 1">
                            <span class="field-label">{{ form.every === 24 ? "At" : "Starting from" }} (your time)</span>
                            <select-box><select v-model.number="form.at">
                                <option v-for="hour in hours" :key="hour.utc" :value="hour.utc">{{ hour.label }}</option>
                            </select></select-box>
                        </label>
                    </div>
                    <label class="field">
                        <span class="field-label">Database dumps on this disk</span>
                        <input class="filter-input" type="number" min="1" max="1000" required v-model.number="form.dumps">
                    </label>
                    <p class="muted small">Complete backups: everything of the last two days, and after that the newest one of this many</p>
                    <div class="settings-pair">
                        <label class="field" v-for="span in spans" :key="span.id">
                            <span class="field-label">{{ span.label }}</span>
                            <input class="filter-input" type="number" :min="span.id === 'daily' ? 1 : 0" max="1000" required v-model.number="form[span.id]">
                        </label>
                    </div>
                </section>

                <section class="card settings-group">
                    <h2>What is saved</h2>
                    <p class="muted small">The database is always part of it.</p>
                    <switch-row v-for="part in parts" :key="part.id" v-model="form[part.id]" :label="part.label" :hint="part.hint"></switch-row>
                    <p class="form-note is-warning" v-if="!form.env">After a loss you have to enter all keys and passwords of the servers again.
                        Keep a copy of <code>.env</code> yourself.</p>
                </section>

                <div class="card site-save">
                    <button class="button" type="submit" :disabled="!idle">{{ waiting === "save" ? (form.enabled ? "Connecting..." : "Saving...") : "Save" }}</button>
                    <p class="error" v-if="!asked && error" role="alert">{{ error }}</p>
                    <p class="muted" v-else-if="saved" role="status">{{ saved }}</p>
                </div>
            </form>

            <section class="card" v-if="backups.length">
                <h2>Saved backups</h2>
                <div class="admin-table-wrap">
                    <table class="table">
                        <thead>
                            <tr><th>When</th><th>Where</th><th>Files</th><th>Size</th><th>ID</th></tr>
                        </thead>
                        <tbody>
                            <tr v-for="backup in backups" :key="backup.place + backup.id">
                                <td>{{ fmtDateTime(backup.time) }}</td>
                                <td>{{ backup.place }}</td>
                                <td>{{ fmtNumber(backup.files) }}</td>
                                <td>{{ size(backup.size) }}</td>
                                <td><code>{{ backup.id }}</code></td>
                            </tr>
                        </tbody>
                    </table>
                </div>
                <p class="muted small">To restore, run <code>docker compose exec backup-files sh /backup-files.sh restore /backups/restored</code> on
                    the server. The README of bjar-docker also explains how to do it on a new machine.</p>
            </section>
        </template>
    </div>
</template>

<script>
    /** Backups: how they are doing, and every setting of them. backup-files.sh of bjar-docker does the work. */
    app.component("admin-backups-view", {
        template: "#admin-backups-view",
        data: () => ({
            loading: true, failed: "", error: "", saved: "",
            status: null, form: null,
            // The action the service was asked for and has not answered yet. asked: the last one came from the buttons at the top.
            waiting: "", asked: false, timer: null, gone: false,
            written: false, generated: false,
            spans: [{ id: "daily", label: "Days" }, { id: "weekly", label: "Weeks" }, { id: "monthly", label: "Months" }],
            parts: [
                { id: "env", label: "Settings and keys", hint: "The .env and what was set in this panel. Needed to start again on a new server." },
                { id: "replays", label: "Replays" },
                { id: "maps", label: "Beatmaps players submitted" },
                { id: "pictures", label: "Profile pictures, banners and screenshots" },
                { id: "website", label: "Data of the website and the plugins" },
                { id: "extra", label: "The extra folder", hint: "The one named in BACKUP_EXTRA of the .env, otherwise the nginx example." }
            ]
        }),
        computed: {
            idle() {
                return this.status.running && this.status.state === "idle" && !this.waiting;
            },
            /** The service forgets the key when the address changes, so that nobody can send it to a server of their own. */
            keepsSecret() {
                const old = this.status.settings;

                return this.status.has_secret && ["kind", "endpoint", "host", "url"].every(name => old[name] === this.form[name]);
            },
            unprotected() {
                return (this.form.kind === "s3" && this.form.endpoint.startsWith("http://"))
                    || (this.form.kind === "rest" && this.form.url.startsWith("http://"));
            },
            hours() {
                return Array.from({ length: 24 }, (_, utc) => {
                    const time = new Date();
                    time.setUTCHours(utc, 0, 0, 0);

                    return { utc, label: time.toLocaleTimeString([], { timeStyle: "short" }), sort: time.getHours() };
                }).sort((a, b) => a.sort - b.sort);
            },
            facts() {
                const { notes, here, there, settings } = this.status;
                const last = at => at ? this.fmtRelative(Number(at)) : "Never";
                const doing = {
                    idle: "Waiting", dump: "Saving the database", here: "Saving on this disk", there: "Sending to the other place",
                    connect: "Connecting", check: "Checking"
                };
                const facts = [
                    { label: "The service is", value: this.status.running ? doing[this.status.state] || "Working" : "Not running" },
                    { label: "On this disk", value: last(notes.last_here) }
                ];

                if (here && here.size) facts.push({ label: "Size on this disk", value: this.size(here.size) });
                facts.push({ label: "In the other place", value: settings.enabled ? last(notes.last_there) : "Switched off" });
                if (there && there.size) facts.push({ label: "Size there", value: this.size(there.size) });
                facts.push({ label: "Next one", value: this.fmtDateTime(this.status.next) });
                if (notes.checked) facts.push({ label: "Last good check", value: last(notes.checked_at) });
                return facts;
            },
            backups() {
                const of = (part, place) => ((part && part.snapshots) || []).map(backup => ({ ...backup, place }));

                return [...of(this.status.here, "This disk"), ...of(this.status.there, "Other place")]
                    .sort((a, b) => new Date(b.time) - new Date(a.time)).slice(0, 30);
            }
        },
        methods: {
            size(bytes) {
                if (!bytes) return "-";
                const step = Math.min(3, Math.floor(Math.log(bytes) / Math.log(1024)));

                return this.fmtDecimal(bytes / 1024 ** step, step ? 1 : 0) + " " + ["B", "KB", "MB", "GB"][step];
            },
            generate() {
                // 24 characters without the ones that look alike: 32 signs, so every byte fits without a preference.
                const signs = "abcdefghjkmnpqrstuvwxyz23456789-";

                this.form.password = Array.from(crypto.getRandomValues(new Uint8Array(24)), byte => signs[byte % 32]).join("");
                this.generated = true;
                this.written = false;
            },
            async load() {
                this.loading = true;
                this.failed = "";

                try {
                    await this.refresh();
                } catch (e) {
                    if (!this.status) this.failed = "unreachable";
                } finally {
                    this.loading = false;
                    clearTimeout(this.timer);
                    if (!this.gone) this.timer = setTimeout(this.load, this.waiting || (this.status && this.status.state !== "idle") ? 1500 : 15000);
                }
            },
            async refresh() {
                this.status = await this.session("GET", "/admin/api/backups");
                if (!this.status.settings) return;
                this.status.notes = this.status.notes || {};
                // Later answers leave alone what somebody is typing.
                if (!this.form) this.form = { ...this.status.settings, secret: "", password: "" };

                const answer = this.status.answer;

                if (this.waiting && answer && answer.id === this.requested) {
                    const action = this.waiting;

                    this.waiting = "";
                    if (answer.error) {
                        this.error = answer.error.charAt(0).toUpperCase() + answer.error.slice(1) + (/[.!?]$/.test(answer.error) ? "" : ".")
                            + (action === "save" ? " Nothing was changed." : "");
                    } else if (action === "save") {
                        this.form = { ...this.status.settings, secret: "", password: "" };
                        this.written = this.generated = false;
                        this.saved = this.form.enabled ? "Saved. The other place answers, and the next backup goes there too." : "Saved.";
                    }
                }
            },
            async ask(action, settings) {
                if (this.waiting) return;
                this.error = this.saved = "";
                this.asked = action !== "save";
                this.waiting = action;

                try {
                    this.requested = (await this.session("POST", "/admin/api/backups", { action, settings })).id;
                    clearTimeout(this.timer);
                    this.timer = setTimeout(this.load, 1000);
                } catch (e) {
                    this.waiting = "";
                    this.error = e.message;
                }
            },
            save() {
                if (this.form.enabled && this.form.password && !this.written) {
                    this.asked = false;
                    this.saved = "";
                    this.error = "Keep the password somewhere else first, and say so above. Without it the backups cannot be opened.";
                    return;
                }
                this.ask("save", this.form);
            }
        },
        created() {
            this.setTitle("Backups");
            this.load();
        },
        unmounted() {
            this.gone = true;
            clearTimeout(this.timer);
        }
    });
</script>
