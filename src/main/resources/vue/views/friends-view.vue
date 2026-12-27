<template id="friends-view">
<div class="page">
    <site-nav></site-nav>
    <page-head title="Followers" icon="fas fa-heart"></page-head>

    <koneko-slot name="page.top"></koneko-slot>

    <section class="card" v-if="pending">
        <h2>Followers</h2>

        <div class="skeleton-rows">
            <div class="skeleton skeleton-row" v-for="n in 4" :key="n"></div>
        </div>
    </section>

    <section class="card" v-else-if="error">
        <h2>Followers</h2>
        <p class="muted">{{ error }}</p>
    </section>

    <template v-else>
        <div class="segments">
            <button type="button" :class="{ active: tab === 'followers' }"
                @click="tab = 'followers'">Followers</button>
            <button type="button" :class="{ active: tab === 'blocked' }"
                @click="openBlocked">Blocked<span v-if="blockedLoaded"> ({{ blocked.length }})</span></button>
        </div>

        <p class="muted" v-if="actionError">{{ actionError }}</p>

        <section class="card friend-grid" v-if="tab === 'blocked'">
            <h2>Blocked <span class="muted" v-if="blocked.length">({{ blocked.length }})</span></h2>

            <p class="muted" v-if="blockedLoading">Loading blocked players&hellip;</p>
            <p class="muted" v-else-if="blockedError">{{ blockedError }}</p>
            <p class="muted" v-else-if="!blocked.length">You have not blocked any players.</p>

            <div class="friend-row row-link" v-else v-for="player in blocked" :key="player.id">
                <a class="friend-identity row-main" :href="'/u/' + player.id">
                    <img class="friend-avatar" :src="avatar(player.id)" :alt="player.name" loading="lazy">

                    <span class="friend-text">
                        <span class="friend-name">{{ player.name }}</span>
                        <span class="friend-meta">
                            <span :class="flagClass(player.country)"></span>
                            <span>{{ (player.country || "").toUpperCase() }}</span>
                        </span>
                    </span>
                </a>

                <span class="friend-actions">
                    <button class="button button-small button-ghost" type="button" :disabled="busy[player.id]"
                        @click="unblock(player)">Unblock</button>
                </span>
            </div>
        </section>

        <template v-else>
        <!-- Both directions at once: the closest thing to friends this model has. -->
        <section class="card friend-grid" v-if="mutual.length">
            <h2>Mutual <span class="muted">({{ mutual.length }})</span></h2>

            <div class="friend-row row-link" v-for="player in mutual" :key="player.id">
                <a class="friend-identity row-main" :href="'/u/' + player.id">
                    <img class="friend-avatar" :src="avatar(player.id)" :alt="player.name" loading="lazy">

                    <span class="friend-text">
                        <span class="friend-name">{{ player.name }}</span>
                        <span class="friend-meta">
                            <span :class="flagClass(player.country)"></span>
                            <span>{{ (player.country || "").toUpperCase() }}</span>
                        </span>
                    </span>
                </a>

                <span class="friend-online" v-if="player.online">
                    <span class="friend-dot"></span>online
                </span>

                <span class="friend-actions">
                    <button class="button button-small button-ghost" type="button" :disabled="busy[player.id]"
                        @click="act(player, 'remove')">Unfollow</button>
                </span>
            </div>
        </section>

        <section class="card friend-grid">
            <h2>Followers <span class="muted" v-if="followers.length">({{ followers.length }})</span></h2>

            <p class="muted" v-if="!followers.length">
                No followers yet.
            </p>

            <div class="friend-row row-link" v-for="player in followers" :key="player.id">
                <a class="friend-identity row-main" :href="'/u/' + player.id">
                    <img class="friend-avatar" :src="avatar(player.id)" :alt="player.name" loading="lazy">

                    <span class="friend-text">
                        <span class="friend-name">{{ player.name }}</span>
                        <span class="friend-meta">
                            <span :class="flagClass(player.country)"></span>
                            <span>{{ (player.country || "").toUpperCase() }}</span>
                        </span>
                    </span>
                </a>

                <span class="friend-online" v-if="player.online">
                    <span class="friend-dot"></span>online
                </span>

                <span class="friend-actions">
                    <button class="button button-small" type="button" :disabled="busy[player.id]"
                        @click="act(player, 'add')">Follow back</button>
                    <button class="button button-small button-ghost" type="button" :disabled="busy[player.id]"
                        @click="act(player, 'decline')">Remove</button>
                </span>
            </div>
        </section>

        <section class="card friend-grid" v-if="following.length">
            <h2>Following <span class="muted">({{ following.length }})</span></h2>

            <div class="friend-row row-link" v-for="player in following" :key="player.id">
                <a class="friend-identity row-main" :href="'/u/' + player.id">
                    <img class="friend-avatar" :src="avatar(player.id)" :alt="player.name" loading="lazy">

                    <span class="friend-text">
                        <span class="friend-name">{{ player.name }}</span>
                        <span class="friend-meta">
                            <span :class="flagClass(player.country)"></span>
                            <span>{{ (player.country || "").toUpperCase() }}</span>
                        </span>
                    </span>
                </a>

                <span class="friend-online" v-if="player.online">
                    <span class="friend-dot"></span>online
                </span>

                <span class="friend-actions">
                    <button class="button button-small button-ghost" type="button" :disabled="busy[player.id]"
                        @click="act(player, 'remove')">Unfollow</button>
                </span>
            </div>
        </section>
        </template>
    </template>

    <koneko-slot name="page.bottom"></koneko-slot>
    <site-footer></site-footer>
</div>
</template>

<script>
    /**
     * The followers page: who follows the account, who the account follows,
     * and where the two overlap. Everything here needs the session, so it all
     * comes from the account routes of this service rather than from the
     * public API.
     */
    app.component("friends-view", {
        template: "#friends-view",
        data: () => ({
            pending: true,
            error: "",
            actionError: "",
            tab: "followers",
            mutual: [],
            followers: [],
            following: [],
            blocked: [],
            blockedLoaded: false,
            blockedLoading: false,
            blockedError: "",
            // One flag per row, so a slow answer never locks the whole page.
            busy: {}
        }),
        methods: {
            avatar(id) {
                return this.avatarOf(id);
            },
            async openBlocked() {
                this.tab = "blocked";
                if (this.blockedLoaded) return;
                this.blockedLoading = true;
                this.blockedError = "";
                try {
                    const answer = await this.session("GET", "/account/blocks");
                    this.blocked = (answer && (answer.blocks || answer.results || answer.users)) || [];
                    this.blockedLoaded = true;
                } catch (e) {
                    this.blockedError = (e && e.message) || "The blocked list could not be loaded.";
                } finally {
                    this.blockedLoading = false;
                }
            },
            async unblock(player) {
                if (this.busy[player.id]) return;
                this.busy[player.id] = true;
                this.actionError = "";
                try {
                    await this.session("POST", "/account/blocks", { id: player.id, action: "unblock" });
                    this.blocked = this.blocked.filter(p => p.id !== player.id);
                } catch (e) {
                    this.actionError = (e && e.message) || "Could not unblock player.";
                } finally {
                    this.busy[player.id] = false;
                }
            },
            apply(answer) {
                this.mutual = (answer && answer.mutual) || [];
                this.followers = (answer && answer.followers) || [];
                this.following = (answer && answer.following) || [];
            },
            async load() {
                try {
                    const answer = await this.session("GET", "/account/friends");

                    this.apply(answer);
                    this.error = "";
                } catch (e) {
                    this.error = (e && e.message) || "The followers list could not be loaded.";
                } finally {
                    this.pending = false;
                }
            },
            async act(player, action) {
                if (this.busy[player.id]) return;

                this.busy[player.id] = true;
                this.actionError = "";

                try {
                    await this.session("POST", "/account/friends",
                        { id: player.id, action: action });

                    // The three lists move together - following a follower moves
                    // them into mutual - so they are simply re-read.
                    await this.load();
                } catch (e) {
                    this.actionError = (e && e.message) || "The request failed.";
                } finally {
                    this.busy[player.id] = false;
                }
            }
        },
        created() {
            this.setTitle("Followers");
            this.load();
        }
    });
</script>
