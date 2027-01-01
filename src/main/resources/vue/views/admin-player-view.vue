<template id="admin-player-view">
    <div class="admin-page">
        <a class="admin-back" href="/admin/players"><i class="fas fa-chevron-left" aria-hidden="true"></i> Players</a>

        <div class="skeleton-rows" v-if="loading">
            <div class="skeleton skeleton-row" v-for="n in 5" :key="n"></div>
        </div>

        <section class="card" v-else-if="error">
            <p class="muted">{{ error }}</p>
        </section>

        <template v-else>
            <!-- Shown after lifting a restriction that a plugin still acts on: the lift went through, but the
                 player's scores are still not accepted, and this says what to do about it. -->
            <section class="card" v-if="notice">
                <p class="small">{{ notice }}</p>
                <button class="button button-small button-ghost" @click="notice = ''">Dismiss</button>
            </section>

            <section class="card player-sheet">
                <div class="player-sheet-head">
                    <img class="admin-profile-avatar" :src="avatar" alt="">

                    <div class="admin-profile-text">
                        <h1>
                            <span :class="flagClass(player.country)" v-if="flagClass(player.country)"
                                :title="countryName(player.country)"></span>
                            {{ player.name }}
                        </h1>

                        <p class="muted small player-sheet-seen">
                            <span class="admin-dot" :class="{ 'is-online': player.online }"></span>
                            {{ player.online ? "Online now" : "Last seen " + fmtRelative(player.latest_activity) }}
                        </p>

                        <p class="admin-badges">
                            <span class="admin-badge is-bad" v-if="player.restricted">Restricted</span>
                            <span class="admin-badge is-warn" v-if="player.silenced">Silenced</span>
                            <span class="admin-badge is-good" v-if="player.supporter">Supporter</span>
                            <span class="admin-badge" v-for="role in roles" :key="role">{{ role }}</span>
                            <span class="group-badge" v-for="group in groups" :key="group.id"
                                :style="groupStyle(group)" :title="group.name">
                                <span v-if="group.icon">{{ group.icon }}</span>
                                <span>{{ group.name }}</span>
                            </span>
                        </p>
                    </div>

                    <a class="button button-ghost button-small" :href="'/u/' + player.id">Public profile</a>
                </div>

                <!-- Why the account is in this state, before anybody changes it. -->
                <p class="form-note is-warning" v-for="state in states" :key="state.id">
                    <strong>{{ state.title }}</strong> {{ state.text }}
                </p>

                <dl class="service-facts">
                    <div v-for="fact in facts" :key="fact.label">
                        <dt>{{ fact.label }}</dt>
                        <dd><a v-if="fact.href" :href="fact.href">{{ fact.value }}</a><template v-else>{{ fact.value }}</template></dd>
                    </div>
                </dl>
            </section>

            <section class="card" v-if="actionGroups.length || resetLink">
                <h3>Actions</h3>

                <div class="player-actions" v-for="group in actionGroups" :key="group.label">
                    <span class="muted small">{{ group.label }}</span>
                    <div class="admin-action-row">
                        <button class="button button-small" type="button" v-for="entry in group.actions" :key="entry.id"
                            :class="entry.danger ? 'button-danger' : 'button-ghost'" @click="act(entry.id)">{{ entry.label }}</button>
                    </div>
                </div>

                <div class="player-actions" v-if="can('restrict') || can('wipe')">
                    <span class="muted small">Maintenance</span>
                    <div class="admin-action-row">
                        <button class="button button-small button-ghost" type="button"
                            :disabled="recalcBusy" @click="recalculatePp">
                            {{ recalcBusy ? "Recalculating..." : "Recalculate PP" }}
                        </button>
                    </div>
                    <p class="muted small" v-if="recalcNotice">{{ recalcNotice }}</p>
                </div>

                <!-- Shown once, here, right after the link is minted: it is not stored
                     anywhere this page can read it back, so a staff member who navigates
                     away has to issue a new one. -->
                <div class="admin-reset-link" v-if="resetLink">
                    <p class="small">
                        <strong>Password reset link for {{ player.name }}.</strong>
                        Send it to them over a channel you trust and nowhere else: anyone
                        who has it can set this account's password.
                    </p>

                    <p class="admin-reset-row">
                        <input class="admin-reset-input" type="text" :value="resetLink" readonly
                            @focus="$event.target.select()">
                        <button class="button button-small button-ghost" @click="copyResetLink">
                            {{ resetCopied ? "Copied" : "Copy" }}
                        </button>
                    </p>

                    <p class="muted small">
                        Valid until {{ fmtDate(resetExpires * 1000) }}
                        ({{ fmtRelative(resetExpires * 1000) }}), and only once.
                        Issuing another link cancels this one.
                    </p>
                </div>
            </section>

            <koneko-slot name="admin.player" :key="'slot' + version"
                :context="{ userId: userId, player: player, can: can, reload: reload }"></koneko-slot>

            <section class="card" v-if="can('restrict') || can('wipe')">
                <h3>Removed scores</h3>
                <admin-removed-scores :user-id="userId" :can="can" :key="'removed' + version" @restored="reload"></admin-removed-scores>
            </section>

            <section class="card">
                <h3>History</h3>
                <admin-log-list :user-id="userId" :key="'log' + version"></admin-log-list>
            </section>

            <section class="card">
                <h3>Play history</h3>

                <p class="muted" v-if="!stats.length">This player has not played yet.</p>

                <div class="admin-table-wrap" v-else>
                    <table class="table player-stats">
                        <thead>
                            <tr>
                                <th>Mode</th>
                                <th class="numeric">PP</th>
                                <th class="numeric">Accuracy</th>
                                <th class="numeric">Plays</th>
                                <th class="numeric">Ranked score</th>
                                <th class="numeric">Max combo</th>
                                <th>Playtime</th>
                            </tr>
                        </thead>
                        <tbody>
                            <tr v-for="row in stats" :key="row.mode">
                                <td>{{ modeName(row.mode) }}</td>
                                <td class="numeric">{{ fmtNumber(Math.round(row.pp)) }}</td>
                                <td class="numeric">{{ fmtAccuracy(row.accuracy / 100) }}</td>
                                <td class="numeric">{{ fmtNumber(row.plays) }}</td>
                                <td class="numeric" :title="fmtNumber(row.ranked_score)">{{ fmtShort(row.ranked_score) }}</td>
                                <td class="numeric">{{ fmtNumber(row.max_combo) }}</td>
                                <td>{{ fmtPlaytime(row.playtime) }}</td>
                            </tr>
                        </tbody>
                    </table>
                </div>
            </section>

            <section class="card" v-if="can('restrict')">
                <h3>Client hashes &amp; linked accounts</h3>
                <p class="muted" v-if="hashesLoading">Loading client hashes&hellip;</p>
                <p class="muted" v-else-if="hashesError">{{ hashesError }}</p>
                <p class="muted" v-else-if="!hashes.length && !linkedAccounts.length">No recorded client hashes.</p>
                <template v-else>
                    <div class="admin-table-wrap" v-if="hashes.length">
                        <table class="table">
                            <thead>
                                <tr>
                                    <th>Uninstall ID</th>
                                    <th>Disk serial</th>
                                    <th>Adapters</th>
                                    <th>Occurrences</th>
                                    <th>Last seen</th>
                                </tr>
                            </thead>
                            <tbody>
                                <tr v-for="(row, idx) in hashes" :key="idx">
                                    <td class="mono small">{{ row.uninstall_id || "-" }}</td>
                                    <td class="mono small">{{ row.disk_serial || "-" }}</td>
                                    <td class="mono small">{{ row.adapters || "-" }}</td>
                                    <td>{{ row.occurrences || 1 }}</td>
                                    <td class="muted small">{{ row.latest_time ? fmtDateTime(row.latest_time) : "-" }}</td>
                                </tr>
                            </tbody>
                        </table>
                    </div>
                    <div v-if="linkedAccounts.length">
                        <h4>Linked accounts</h4>
                        <ul class="plain-list">
                            <li class="row-link" v-for="acc in linkedAccounts" :key="acc.id">
                                <a class="row-main" :href="'/admin/players/' + acc.id">{{ acc.name || ("Player #" + acc.id) }}</a>
                                <span class="admin-badge is-bad" v-if="acc.restricted">Restricted</span>
                                <span class="muted small" v-if="acc.matched && acc.matched.length">{{ acc.matched.join(", ") }}</span>
                            </li>
                        </ul>
                    </div>
                </template>
            </section>

            <section class="card" v-if="logins.length">
                <h3>Latest logins with osu!(stable)</h3>
                <ul class="plain-list">
                    <li v-for="(login, index) in logins" :key="index">
                        <span>{{ fmtDateTime(login.time) }}</span>
                        <span class="muted small">Version {{ login.version }}, {{ login.stream }}</span>
                    </li>
                </ul>
            </section>
        </template>

        <admin-action-dialog :open="!!dialog"
            :title="dialog ? dialog.title : ''"
            :text="dialog ? dialog.text || '' : ''"
            :notice="dialog ? dialog.notice || null : null"
            :fields="dialog ? dialog.fields : []"
            :confirm-label="dialog ? dialog.confirm : 'Confirm'"
            :danger="dialog ? !!dialog.danger : false"
            :busy="dialogBusy" :error="dialogError"
            @close="closeDialog" @submit="runAction"></admin-action-dialog>
    </div>
</template>

<script>
    /** One account, as staff need to see it: who they are, what has been done to them and why, and the actions. */
    app.component("admin-player-view", {
        template: "#admin-player-view",
        props: {
            /**
             * Handed down by admin-panel-view, which owns the shell now.
             *
             * The default refuses everything: a section rendered without it shows
             * no action buttons at all, which is the safe way to be wrong.
             */
            can: { type: Function, default: () => () => false }
        },
        data: () => ({
            loading: true,
            error: "",
            userId: 0,
            player: {},
            email: "",
            logs: [],
            stats: [],
            clan: null,
            logins: [],
            twoFactor: false,
            // Goes up with every load, so the parts that load for themselves start again and a new picture shows.
            version: 0,
            // The account's current groups, and every group that exists. The
            // second list is only fetched when the caller may change membership.
            groups: [],
            allGroups: [],
            // What a plugin had to say after a restriction was lifted.
            notice: "",
            dialog: null,
            dialogBusy: false,
            dialogError: "",
            // The last reset link issued from this page. Kept in memory only: the API
            // never hands a ticket out twice, so there is nothing to come back to.
            resetLink: "",
            resetExpires: 0,
            resetCopied: false,
            hashes: [],
            linkedAccounts: [],
            hashesLoading: false,
            hashesError: "",
            recalcBusy: false,
            recalcNotice: ""
        }),
        computed: {
            avatar() {
                return this.avatarOf(this.userId) + "?" + this.version;
            },
            roles() {
                return (this.player.roles || []).filter(role => role !== "supporter").map(role => role.replace(/_/g, " "));
            },
            facts() {
                const player = this.player;

                return [
                    { label: "Player number", value: player.id },
                    { label: "Email", value: this.email },
                    { label: "Country", value: this.countryName(player.country) || "Unknown" },
                    { label: "Joined", value: this.fmtDate(player.creation_time) },
                    { label: "Clan", value: this.clan ? "[" + this.clan.tag + "] " + this.clan.name : "None",
                        href: this.clan ? "/clans/" + this.clan.id : "" },
                    { label: "Authenticator app", value: this.twoFactor ? "On" : "Off" },
                    { label: "Supporter until", value: player.supporter ? this.fmtDate(player.donor_end) : "Not a supporter" }
                ];
            },
            states() {
                const states = [];
                const because = action => {
                    const entry = this.logs.find(log => log.action === action);

                    return entry ? "By " + entry.from_name + ", " + this.fmtDateTime(entry.time) + ". " + (entry.message || "No reason was given.")
                        : "Nothing about it is in the history.";
                };

                if (this.player.restricted) states.push({ id: "restrict", title: "Restricted.", text: because("restrict") });

                if (this.player.silenced) {
                    states.push({ id: "silence", title: "Silenced until " + this.fmtDateTime(this.player.silence_end) + ".",
                        text: because("silence") });
                }

                return states;
            },
            actionGroups() {
                const player = this.player;

                return [
                    { label: "Moderation", actions: [
                        { id: "note", label: "Add note" },
                        player.silenced ? { id: "unsilence", needs: "silence", label: "Unsilence" } : { id: "silence", label: "Silence" },
                        player.restricted ? { id: "unrestrict", needs: "restrict", label: "Unrestrict" }
                            : { id: "restrict", label: "Restrict", danger: true },
                        { id: "profile-clear", label: "Clean profile" }
                    ] },
                    { label: "Account", actions: [
                        { id: "name", needs: "rename", label: "Rename" },
                        { id: "country", label: "Change country" },
                        { id: "password-reset", label: "Password link" }
                    ] },
                    { label: "Rights", actions: [
                        { id: "donator", needs: "supporter", label: "Give supporter" },
                        { id: "groups", label: "Groups" },
                        { id: "privileges-add", needs: "privileges", label: "Add privilege" },
                        { id: "privileges-remove", needs: "privileges", label: "Remove privilege" }
                    ] },
                    { label: "Scores", actions: [{ id: "wipe", label: "Wipe scores", danger: true }] }
                ].map(group => ({ label: group.label, actions: group.actions.filter(entry => this.can(entry.needs || entry.id)) }))
                    .filter(group => group.actions.length);
            }
        },
        methods: {
            async load() {
                try {
                    const answer = await this.session("GET",
                        "/admin/api/player?user_id=" + this.userId);

                    this.player = (answer && answer.player) || {};
                    this.email = (answer && answer.email) || "unknown";
                    this.logs = (answer && answer.logs) || [];
                    this.stats = (answer && answer.stats) || [];
                    this.clan = (answer && answer.clan) || null;
                    this.logins = (answer && answer.logins) || [];
                    this.twoFactor = !!(answer && answer.two_factor);
                    this.version++;
                    this.groups = (answer && answer.groups) || [];
                    this.error = "";

                    this.setTitle(this.player.name || "Player");

                    // The groups dialog needs every group that exists, not only
                    // the account's own. Fetched with the page rather than on
                    // click, so the dialog opens instantly.
                    if (this.can("groups")) {
                        try {
                            const groupsAnswer = await this.session("GET", "/admin/api/groups");
                            this.allGroups = (groupsAnswer && groupsAnswer.groups) || [];
                        } catch (e) {
                            this.allGroups = [];
                        }
                    }

                    if (this.can("restrict")) {
                        this.loadHashes();
                    }
                } catch (e) {
                    this.error = e.message || "That account could not be loaded.";
                } finally {
                    this.loading = false;
                }
            },
            reload() {
                return this.load();
            },
            async loadHashes() {
                this.hashesLoading = true;
                this.hashesError = "";
                try {
                    const answer = await this.session("GET", "/admin/api/player/" + this.userId + "/hashes");
                    this.hashes = (answer && answer.hashes) || [];
                    this.linkedAccounts = (answer && (answer.linked_accounts || answer.accounts || answer.matches)) || [];
                } catch (e) {
                    this.hashesError = e.message || "Could not load client hashes.";
                } finally {
                    this.hashesLoading = false;
                }
            },
            async recalculatePp() {
                if (this.recalcBusy || !await this.ask({ title: "Recalculate the pp of " + (this.player.name || "this player") + "?",
                    confirm: "Recalculate" })) return;
                this.recalcBusy = true;
                this.recalcNotice = "";
                try {
                    await this.session("POST", "/admin/api/player/" + this.userId + "/recalc", {});
                    this.recalcNotice = "PP recalculation completed.";
                    await this.load();
                } catch (e) {
                    this.recalcNotice = e.message || "Could not recalculate PP.";
                } finally {
                    this.recalcBusy = false;
                }
            },
            act(action) {
                this.dialogError = "";
                this.dialog = Object.assign({ action: action }, this.spec(action));
            },
            modeOptions() {
                const options = [{ value: -1, label: "Every mode" }];

                // There is no mode 7: relax does not exist for mania.
                [0, 1, 2, 3, 4, 5, 6, 8].forEach(mode => options.push({ value: mode, label: this.modeName(mode) }));

                return options;
            },
            privilegeOptions() {
                return [
                    "UNRESTRICTED", "VERIFIED", "WHITELISTED", "SUPPORTER", "PREMIUM",
                    "ALUMNI", "TOURNEY_MANAGER", "NOMINATOR", "MODERATOR",
                    "ADMINISTRATOR", "DEVELOPER"
                ].map(name => ({ value: name, label: name.replace(/_/g, " ") }));
            },
            heldPrivilegeOptions() {
                const held = (this.player.roles || [])
                    .map(role => String(role).trim().toUpperCase())
                    .filter(role => role.length > 0);

                if (!held.length) return this.privilegeOptions();

                return held.map(name => ({ value: name, label: name.replace(/_/g, " ") }));
            },
            spec(action) {
                const who = this.player.name || "this account";
                const reason = required => ({
                    key: "reason",
                    label: "Reason",
                    required: required,
                    hint: "Kept in this account's staff history."
                });

                if (action === "restrict") {
                    return {
                        title: "Restrict " + who,
                        confirm: "Restrict",
                        danger: true,
                        fields: [reason(true)]
                    };
                }

                if (action === "unrestrict") {
                    return {
                        title: "Unrestrict " + who,
                        confirm: "Unrestrict",
                        fields: [reason(false)]
                    };
                }

                if (action === "silence") {
                    return {
                        title: "Silence " + who,
                        confirm: "Silence",
                        fields: [
                            {
                                key: "duration",
                                label: "Duration",
                                value: "1h",
                                required: true,
                                hint: "For example 30m, 2h or 1d."
                            },
                            reason(true)
                        ]
                    };
                }

                if (action === "unsilence") {
                    return {
                        title: "Unsilence " + who,
                        confirm: "Unsilence",
                        fields: [reason(false)]
                    };
                }

                if (action === "note") {
                    return {
                        title: "Add a note to " + who,
                        text: "Only staff will see this.",
                        confirm: "Add note",
                        fields: [{
                            key: "message",
                            label: "Note",
                            type: "textarea",
                            required: true
                        }]
                    };
                }

                if (action === "donator") {
                    return {
                        title: "Give supporter to " + who,
                        confirm: "Give supporter",
                        fields: [{
                            key: "duration",
                            label: "Duration",
                            value: "30d",
                            required: true,
                            hint: "For example 30d. Use 0 to take it away."
                        }]
                    };
                }

                if (action === "country") {
                    return {
                        title: "Change the country of " + who,
                        confirm: "Change country",
                        fields: [{
                            key: "country",
                            label: "Country code",
                            value: String(this.player.country || "").toUpperCase(),
                            required: true,
                            maxlength: 2,
                            hint: "Two letters, for example DE."
                        }]
                    };
                }

                if (action === "name") {
                    return {
                        title: "Rename " + who,
                        confirm: "Rename",
                        fields: [{
                            key: "name",
                            label: "New username",
                            value: this.player.name || "",
                            required: true
                        }]
                    };
                }

                if (action === "privileges-add") {
                    return {
                        title: "Give privileges to " + who,
                        confirm: "Add privileges",
                        fields: [{
                            key: "privs",
                            label: "Privileges",
                            type: "checks",
                            required: true,
                            options: this.privilegeOptions(),
                            hint: "Tick every privilege to add."
                        }]
                    };
                }

                if (action === "privileges-remove") {
                    return {
                        title: "Take privileges from " + who,
                        confirm: "Remove privileges",
                        danger: true,
                        fields: [{
                            key: "privs",
                            label: "Privileges",
                            type: "checks",
                            required: true,
                            options: this.heldPrivilegeOptions(),
                            hint: "Tick every privilege to take away."
                        }]
                    };
                }

                if (action === "groups") {
                    return {
                        title: "Groups of " + who,
                        text: "Tick every group the account belongs to. The rest is removed.",
                        confirm: "Save groups",
                        fields: [{
                            key: "groups",
                            label: "Groups",
                            type: "checks",
                            options: this.allGroups.map(group => ({
                                value: group.id,
                                label: (group.icon ? group.icon + " " : "") + group.name
                            })),
                            value: this.groups.map(group => group.id)
                        }]
                    };
                }

                if (action === "profile-clear") {
                    return {
                        title: "Clean the profile of " + who,
                        text: "Takes down what breaks the rules. Uploaded pictures are deleted and cannot be brought back.",
                        confirm: "Remove",
                        danger: true,
                        fields: [
                            {
                                key: "parts",
                                label: "Remove",
                                type: "checks",
                                required: true,
                                options: [
                                    { value: "avatar", label: "Profile picture" },
                                    { value: "banner", label: "Banner" },
                                    { value: "background", label: "Page background" },
                                    { value: "badge", label: "Custom badge" },
                                    { value: "about", label: "Text about themselves" }
                                ]
                            },
                            reason(true)
                        ]
                    };
                }

                if (action === "wipe") {
                    return {
                        title: "Wipe " + who,
                        text: "Every score and statistic in the chosen mode is removed."
                            + " An administrator can restore them for a while, on this page and under Wipes.",
                        confirm: "Wipe",
                        danger: true,
                        fields: [{
                            key: "mode",
                            label: "Mode",
                            type: "select",
                            options: this.modeOptions()
                        }, reason(false)]
                    };
                }

                if (action === "password-reset") {
                    return {
                        title: "Reset the password of " + who,
                        text: "This does not change the password. It makes a one time link that"
                            + " lets " + who + " choose a new one, and cancels any earlier link."
                            + " Make sure you know who you are talking to before you send it,"
                            + " and never set a password on their behalf.",
                        confirm: "Create link",
                        fields: [{
                            key: "expires_in_hours",
                            label: "Valid for",
                            type: "select",
                            value: 24,
                            options: [
                                { value: 1, label: "1 hour" },
                                { value: 6, label: "6 hours" },
                                { value: 24, label: "24 hours" },
                                { value: 72, label: "3 days" },
                                { value: 168, label: "7 days" }
                            ],
                            hint: "Shorter is safer. The link stops working after it is used."
                        }]
                    };
                }

                return { title: "Confirm", confirm: "Confirm", fields: [] };
            },
            async runAction(values) {
                if (!this.dialog) return;

                const body = Object.assign({ user_id: this.userId }, values);

                if (body.mode !== undefined) body.mode = Number(body.mode);
                if (body.expires_in_hours !== undefined) {
                    body.expires_in_hours = Number(body.expires_in_hours);
                }

                this.dialogBusy = true;
                this.dialogError = "";

                try {
                    const action = this.dialog.action;

                    // Membership is a set: it goes to its own endpoint as one
                    // call rather than one per checkbox.
                    const answer = action === "groups"
                        ? await this.session("POST", "/admin/api/group-members", {
                            action: "set",
                            user_id: this.userId,
                            group_ids: (body.groups || []).map(Number)
                        })
                        : await this.session("POST", "/admin/api/" + action, body);

                    this.dialog = null;

                    // A plugin may still act on the account, and the staff member is told.
                    if (action === "unrestrict" && answer && answer.body && answer.body.notice) {
                        this.notice = answer.body.notice;
                    }

                    // A reset link is the one action whose answer matters to the person who
                    // asked for it, so it is kept and shown instead of being thrown away.
                    if (action === "password-reset") {
                        const issued = (answer && answer.body) || {};

                        this.resetLink = window.location.origin
                            + (issued.path || ("/reset-password?token=" + issued.token));
                        this.resetExpires = issued.expires_at || 0;
                        this.resetCopied = false;
                    }

                    // The history has just gained a line, so the page is reloaded
                    // rather than patched: the new line is the point.
                    await this.reload();
                } catch (e) {
                    this.dialogError = e.message || "That could not be done.";
                } finally {
                    this.dialogBusy = false;
                }
            },
            async copyResetLink() {
                try {
                    await navigator.clipboard.writeText(this.resetLink);
                    this.resetCopied = true;
                } catch (e) {
                    // No clipboard permission, or an insecure origin. The field next to the
                    // button is selectable, so there is nothing to recover from.
                    this.resetCopied = false;
                }
            },
            closeDialog() {
                this.dialog = null;
                this.dialogError = "";
            }
        },
        created() {
            const parts = window.location.pathname.split("/").filter(part => part.length > 0);

            this.userId = Number(parts[parts.length - 1]) || 0;
            this.setTitle("Player");
            this.load();
        }
    });
</script>
