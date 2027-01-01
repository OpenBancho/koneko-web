<template id="clan-view">
    <div class="page">
        <site-nav></site-nav>

        <page-head :title="clan ? clan.name : 'Clan'" icon="fas fa-shield-alt"
            :subtitle="clan ? 'Clan since ' + fmtDate(clan.created_at) : ''">
            <template v-if="clan && own">
                <a class="button button-small" href="/clan" v-if="ownClanId === clan.id">Manage my clan</a>
                <button class="button button-small button-ghost" type="button" :disabled="busy"
                    v-else-if="pending" @click="act('cancel')">Withdraw request</button>
                <button class="button button-small" type="button" :disabled="busy"
                    v-else-if="!ownClanId && clan.open" @click="act('request')">Ask to join</button>
            </template>
        </page-head>

        <koneko-slot name="clan.top" :context="{ clanId: id }"></koneko-slot>
        <koneko-slot name="page.top"></koneko-slot>

        <p class="notice" v-if="notice" role="status">{{ notice }}</p>

        <section class="card" v-if="loading || failed">
            <load-state :loading="loading" :failed="failed === 'missing' ? '' : failed" empty @retry="load"
                title="This clan does not exist" text="It may have been disbanded.">
                <a class="button button-ghost button-small" href="/leaderboard/clans">All clans</a>
            </load-state>
        </section>

        <template v-else-if="clan">
            <section class="card clan-card">
                <div class="clan-intro">
                    <img class="clan-flag" v-if="clan.flag" :src="clan.flag" alt="">
                    <span class="clan-mark" aria-hidden="true" v-else>{{ clan.tag }}</span>
                    <div>
                        <p class="clan-text" v-if="clan.description">{{ clan.description }}</p>
                        <p class="muted" v-else>This clan has not written anything about itself yet.</p>
                        <p class="muted small">
                            {{ clan.open ? "Accepts requests to join" : "Does not accept new members right now" }}
                        </p>
                    </div>
                </div>

                <dl class="fact-strip">
                    <div><dt>Rank</dt><dd>{{ fmtRank(stats.rank) }}</dd></div>
                    <div><dt>Performance</dt><dd>{{ fmtNumber(stats.pp) }}</dd></div>
                    <div><dt>Ranked score</dt><dd :title="fmtNumber(stats.rscore)">{{ fmtShort(stats.rscore) }}</dd></div>
                    <div><dt>Accuracy</dt><dd>{{ stats.plays ? fmtAccuracy(stats.acc) : "-" }}</dd></div>
                    <div><dt>Play count</dt><dd>{{ fmtNumber(stats.plays) }}</dd></div>
                    <div><dt>Members</dt><dd>{{ fmtNumber(stats.members) }}</dd></div>
                </dl>
            </section>

            <mode-picker :model-value="mode" @update:model-value="pickMode"></mode-picker>

            <section class="card">
                <h2>Members</h2>

                <table class="table rank-table">
                    <thead>
                        <tr>
                            <th>Player</th>
                            <th class="wide-only">Role</th>
                            <th class="numeric wide-only">Last seen</th>
                            <th class="numeric wide-only">Accuracy</th>
                            <th class="numeric wide-only">Play count</th>
                            <th class="numeric">Performance</th>
                        </tr>
                    </thead>
                    <tbody>
                        <tr class="row-link" v-for="member in members" :key="member.id">
                            <td>
                                <span class="rank-name">
                                    <country-flag :code="member.country"></country-flag>
                                    <img class="rank-avatar" :src="avatarOf(member.id)" alt="" width="28" height="28" loading="lazy">
                                    <a class="row-main" :href="'/u/' + member.id + (mode ? '?mode=' + mode : '')">{{ member.name }}</a>
                                    <i class="fas fa-crown clan-crown" v-if="member.role === 'owner'" title="Owner"></i>
                                </span>
                            </td>
                            <td class="wide-only">{{ roleName(member.role) }}</td>
                            <td class="numeric wide-only">{{ fmtRelative(member.latest_activity) }}</td>
                            <td class="numeric wide-only">{{ member.plays ? fmtAccuracy(member.acc) : "-" }}</td>
                            <td class="numeric wide-only">{{ fmtNumber(member.plays) }}</td>
                            <td class="numeric rank-main">{{ fmtNumber(member.pp) }}</td>
                        </tr>
                    </tbody>
                </table>
            </section>

            <section class="card" v-if="isModerator">
                <h2>Moderate this clan</h2>
                <p class="muted small">Fields left empty stay as they are. The reason goes into the staff log.</p>

                <form class="form-grid" @submit.prevent="moderate('update')">
                    <label>Name<input v-model.trim="staff.name" maxlength="16" :placeholder="clan.name"></label>
                    <label>Tag<input v-model.trim="staff.tag" maxlength="6" :placeholder="clan.tag"></label>
                    <label>New owner
                        <select-box><select v-model="staff.owner">
                            <option :value="0">Keep the current owner</option>
                            <option v-for="member in heirs" :key="member.id" :value="member.id">{{ member.name }}</option>
                        </select></select-box></label>
                    <label class="form-wide">Reason<input v-model.trim="staff.reason" required maxlength="200"></label>
                    <div class="form-wide form-actions">
                        <button class="button button-small" type="submit" :disabled="busy">Save</button>
                        <button class="button button-small button-ghost" type="button" :disabled="busy || !clan.description"
                            @click="moderate('update', { description: '' })">Clear description</button>
                        <button class="button button-small button-ghost" type="button" :disabled="busy || !clan.flag"
                            @click="moderate('update', { flag: null })">Remove picture</button>
                        <button class="button button-small button-ghost" type="button" :disabled="busy || !staff.owner"
                            @click="moderate('transfer', { user_id: staff.owner })">Make owner</button>
                        <button class="button button-small button-danger" type="button" :disabled="busy"
                            @click="moderate('disband')">Disband clan</button>
                    </div>
                </form>
            </section>
        </template>

        <koneko-slot name="page.bottom"></koneko-slot>
        <koneko-slot name="clan.bottom" :context="{ clanId: id }"></koneko-slot>
        <site-footer></site-footer>
    </div>
</template>

<script>
    app.component("clan-view", {
        template: "#clan-view",
        data: () => ({
            loading: true, failed: "", id: 0, mode: 0, clan: null, stats: {}, members: [],
            // What /account/clan says about the visitor; null for somebody who is not logged in.
            own: null, busy: false, notice: "",
            staff: { name: "", tag: "", owner: 0, reason: "" }
        }),
        computed: {
            ownClanId() {
                return this.own && this.own.clan ? this.own.clan.id : 0;
            },
            pending() {
                return ((this.own && this.own.pending) || []).includes(this.id);
            },
            heirs() {
                return this.members.filter(member => member.role !== "owner");
            },
            // Only decides whether the form is drawn; the API checks the privileges again.
            isModerator() {
                const user = this.$koneko.user;

                return !!user && ((user.priv || 0) & ((1 << 12) | (1 << 13) | (1 << 14))) !== 0;
            }
        },
        methods: {
            roleName(role) {
                return { owner: "Owner", officer: "Officer" }[role] || "Member";
            },
            pickMode(mode) {
                this.mode = mode;
                this.load();
            },
            load() {
                this.keepAddress({ mode: this.mode });

                return this.loadFast("clan:" + this.id + ":" + this.mode,
                    () => this.api("get_clan", { id: this.id, mode: this.mode }),
                    body => {
                        this.clan = body.clan;
                        this.stats = body.stats || {};
                        this.members = body.members || [];
                        this.setTitle(body.clan.name);
                    });
            },
            async loadOwn() {
                if (!this.$koneko.user) return;

                try {
                    this.own = await this.session("GET", "/account/clan");
                } catch (e) {
                    // Without it the page simply offers no button.
                }
            },
            async run(work, done) {
                this.busy = true;
                this.notice = "";

                try {
                    await work();
                    this.notice = done;
                } catch (e) {
                    this.notice = e.message;
                } finally {
                    this.busy = false;
                }
            },
            async act(action) {
                await this.run(() => this.session("POST", "/account/clan", { action: action, clan_id: this.id }),
                    action === "request" ? "Your request was sent. The clan's owner or an officer decides about it."
                        : "Your request was withdrawn.");
                this.loadOwn();
            },
            async moderate(action, extra) {
                if (!this.staff.reason) {
                    this.notice = "Give a reason first.";
                    return;
                }

                if (action === "disband" && !await this.ask({ title: "Disband " + this.clan.name + "?", text: "This cannot be undone.",
                    confirm: "Disband", danger: true })) {
                    return;
                }

                const body = Object.assign({ action: action, clan_id: this.id, reason: this.staff.reason }, extra);

                if (action === "update" && !extra) {
                    if (this.staff.name) body.name = this.staff.name;
                    if (this.staff.tag) body.tag = this.staff.tag;
                }

                await this.run(() => this.session("POST", "/admin/api/clans", body),
                    action === "disband" ? "The clan was disbanded." : "The clan was changed.");
                this.staff.owner = 0;
                this.load();
            }
        },
        created() {
            this.id = Number(window.location.pathname.split("/")[2]) || 0;
            this.mode = this.modeFromAddress();
            this.setTitle("Clan");
            this.load();
            this.loadOwn();
        }
    });
</script>
