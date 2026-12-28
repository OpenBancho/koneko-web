<template id="my-clan-view">
    <div class="page">
        <site-nav></site-nav>

        <page-head title="My clan" icon="fas fa-shield-alt" :subtitle="clan ? '[' + clan.tag + '] ' + clan.name : ''">
            <a class="button button-small button-ghost" v-if="clan" :href="'/clans/' + clan.id">Clan page</a>
        </page-head>

        <p class="notice" v-if="notice" role="status">{{ notice }}</p>
        <p class="notice notice-error" v-if="error" role="alert">{{ error }}</p>

        <section class="card" v-if="loading || failed">
            <load-state :loading="loading" :failed="failed" :rows="4" @retry="load"></load-state>
        </section>

        <template v-else-if="!clan">
            <section class="card">
                <h2>Join a clan</h2>
                <p class="muted">Open the page of a clan and ask to join. You can only be in one clan at a time.</p>

                <ul class="plain-list" v-if="pending.length">
                    <li class="row-link" v-for="entry in pending" :key="entry.id">
                        <a class="row-main" :href="'/clans/' + entry.id">{{ entry.name }}</a>
                        <span class="muted">waiting for an answer</span>
                        <button class="button button-ghost button-small" type="button" :disabled="busy"
                            @click="act({ action: 'cancel', clan_id: entry.id }, 'Your request was withdrawn.')">Withdraw</button>
                    </li>
                </ul>

                <a class="button button-ghost" href="/leaderboard/clans">See all clans</a>
            </section>

            <section class="card">
                <h2>Found a clan</h2>
                <p class="muted">The tag stands in front of the names of all members in the rankings.</p>

                <form class="form-grid" @submit.prevent="create">
                    <label>Name<input v-model.trim="form.name" required minlength="2" maxlength="16"></label>
                    <label>Tag<input v-model.trim="form.tag" required maxlength="6"></label>
                    <label class="form-wide">Description (optional)
                        <textarea v-model="form.description" rows="4" maxlength="512"></textarea></label>
                    <div class="form-wide form-actions">
                        <button class="button" type="submit" :disabled="busy">Found clan</button>
                    </div>
                </form>
            </section>
        </template>

        <template v-else>
            <section class="card" v-if="role !== 'member'">
                <h2>Requests to join <span class="muted" v-if="requests.length">({{ requests.length }})</span></h2>
                <p class="muted" v-if="!requests.length">Nobody is waiting for an answer.</p>

                <ul class="plain-list" v-else>
                    <li class="row-link" v-for="player in requests" :key="player.id">
                        <img class="rank-avatar" :src="avatarOf(player.id)" alt="" width="28" height="28">
                        <country-flag :code="player.country"></country-flag>
                        <a class="row-main" :href="'/u/' + player.id">{{ player.name }}</a>
                        <span class="muted">{{ fmtRelative(player.created_at) }}</span>
                        <span class="plain-list-actions">
                            <button class="button button-small" type="button" :disabled="busy"
                                @click="act({ action: 'accept', user_id: player.id }, player.name + ' is now a member.')">Accept</button>
                            <button class="button button-ghost button-small" type="button" :disabled="busy"
                                @click="act({ action: 'decline', user_id: player.id }, 'The request was declined.')">Decline</button>
                        </span>
                    </li>
                </ul>
            </section>

            <section class="card">
                <h2>Members <span class="muted">({{ members.length }} of 50)</span></h2>

                <ul class="plain-list">
                    <li class="row-link" v-for="member in members" :key="member.id">
                        <img class="rank-avatar" :src="avatarOf(member.id)" alt="" width="28" height="28" loading="lazy">
                        <country-flag :code="member.country"></country-flag>
                        <a class="row-main" :href="'/u/' + member.id">{{ member.name }}</a>
                        <span class="muted">{{ { owner: "Owner", officer: "Officer" }[member.role] || "Member" }}</span>

                        <span class="plain-list-actions" v-if="member.id !== $koneko.user.id && member.role !== 'owner'">
                            <template v-if="role === 'owner'">
                                <button class="button button-ghost button-small" type="button" :disabled="busy"
                                    v-if="member.role === 'member'"
                                    @click="act({ action: 'promote', user_id: member.id }, member.name + ' is now an officer.')">Make officer</button>
                                <button class="button button-ghost button-small" type="button" :disabled="busy" v-else
                                    @click="act({ action: 'demote', user_id: member.id }, member.name + ' is a member again.')">Remove as officer</button>
                                <button class="button button-ghost button-small" type="button" :disabled="busy"
                                    @click="sure('Make ' + member.name + ' the owner of this clan? You become an officer.')
                                        && act({ action: 'transfer', user_id: member.id }, member.name + ' owns the clan now.')">Make owner</button>
                            </template>

                            <button class="button button-ghost button-small is-danger" type="button" :disabled="busy"
                                v-if="role === 'owner' || (role === 'officer' && member.role === 'member')"
                                @click="sure('Remove ' + member.name + ' from the clan?')
                                    && act({ action: 'kick', user_id: member.id }, member.name + ' was removed.')">Remove</button>
                        </span>
                    </li>
                </ul>
            </section>

            <section class="card" v-if="role === 'owner'">
                <h2>Clan settings</h2>

                <form class="form-grid" @submit.prevent="save">
                    <label>Name<input v-model.trim="form.name" required minlength="2" maxlength="16"></label>
                    <label>Tag<input v-model.trim="form.tag" required maxlength="6"></label>
                    <label class="form-wide">Description
                        <textarea v-model="form.description" rows="4" maxlength="512"></textarea></label>
                    <label class="form-wide form-check">
                        <input type="checkbox" v-model="form.open"> Players may ask to join
                    </label>
                    <div class="form-wide form-actions">
                        <button class="button" type="submit" :disabled="busy">Save changes</button>
                    </div>
                </form>
            </section>

            <section class="card" v-if="role === 'owner'">
                <h2>Clan picture</h2>
                <p class="muted">osu!(lazer) shows it beside the name of every member, twice as wide as tall. PNG or JPEG.</p>

                <img class="clan-flag" v-if="flag" :src="flag" alt="The picture of your clan">
                <input ref="flagInput" class="avatar-input" type="file" hidden accept="image/png,image/jpeg" @change="cropFlag">

                <div class="form-actions">
                    <button class="button" type="button" :disabled="busy" @click="$refs.flagInput.click()">
                        {{ flag ? "Replace picture" : "Upload picture" }}</button>
                    <button class="button button-ghost" type="button" :disabled="busy" v-if="flag"
                        @click="act({ action: 'update', flag: null }, 'The picture was removed.')">Remove picture</button>
                </div>

                <settings-crop-dialog ref="cropDialog" @saved="onFlagSaved" @error="error = $event"></settings-crop-dialog>
            </section>

            <section class="card card-danger">
                <template v-if="role === 'owner'">
                    <h2>Disband clan</h2>
                    <p class="muted">Every member loses the tag, and the clan leaves the ranking. This cannot be undone.
                        To leave without disbanding, make somebody else the owner first.</p>
                    <button class="button button-danger" type="button" :disabled="busy"
                        @click="sure('Disband ' + clan.name + '? This cannot be undone.')
                            && act({ action: 'disband' }, 'The clan was disbanded.')">Disband clan</button>
                </template>

                <template v-else>
                    <h2>Leave clan</h2>
                    <p class="muted">You can ask to join again later.</p>
                    <button class="button button-danger" type="button" :disabled="busy"
                        @click="sure('Leave ' + clan.name + '?') && act({ action: 'leave' }, 'You left the clan.')">Leave clan</button>
                </template>
            </section>
        </template>

        <site-footer></site-footer>
    </div>
</template>

<script>
    app.component("my-clan-view", {
        template: "#my-clan-view",
        data: () => ({
            loading: true, failed: "", busy: false, notice: "", error: "",
            clan: null, role: "", flag: "", requests: [], pending: [], members: [],
            form: { name: "", tag: "", description: "", open: true }
        }),
        methods: {
            sure(question) {
                return window.confirm(question);
            },
            async load() {
                this.failed = "";

                try {
                    const own = await this.session("GET", "/account/clan");
                    const pages = own.clan ? [own.clan.id] : own.pending || [];
                    const clans = await Promise.all(pages.map(id => this.apiQuietly("get_clan", { id: id })));

                    this.clan = own.clan;
                    this.role = own.role || "";
                    this.requests = own.requests || [];
                    this.members = own.clan && clans[0] ? clans[0].members : [];
                    this.pending = own.clan ? [] : clans.filter(Boolean).map(answer => answer.clan);

                    const full = own.clan && clans[0] ? clans[0].clan : null;

                    this.flag = (full && full.flag) || "";
                    this.form = full
                        ? { name: full.name, tag: full.tag, description: full.description || "", open: !!full.open }
                        : { name: "", tag: "", description: "", open: true };
                } catch (e) {
                    this.failed = "unreachable";
                } finally {
                    this.loading = false;
                }
            },
            // Every step answers the same way: do it, say what happened, read the clan again.
            async act(body, done) {
                this.busy = true;
                this.notice = "";
                this.error = "";

                try {
                    await this.session("POST", "/account/clan", body);
                    this.notice = done;
                    await this.load();
                } catch (e) {
                    this.error = e.message;
                } finally {
                    this.busy = false;
                    window.scrollTo(0, 0);
                }
            },
            cropFlag(event) {
                const file = event.target.files[0];

                event.target.value = "";
                this.error = "";
                if (file) this.$refs.cropDialog.open(file, "clan");
            },
            onFlagSaved(saved) {
                this.flag = saved.path;
                this.notice = "The picture was changed. The game shows it after a restart.";
            },
            create() {
                return this.act({
                    action: "create", name: this.form.name, tag: this.form.tag, description: this.form.description
                }, "Your clan was founded.");
            },
            save() {
                return this.act(Object.assign({ action: "update" }, this.form), "Your changes were saved.");
            }
        },
        created() {
            this.setTitle("My clan");
            this.load();
        }
    });
</script>
