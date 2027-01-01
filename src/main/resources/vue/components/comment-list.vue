<template id="comment-list">
    <section class="card comments" v-if="available">
        <div class="comments-head">
            <h2>Comments <span class="muted" v-if="total">({{ fmtNumber(total) }})</span></h2>

            <div class="segments" role="group" aria-label="Order" v-if="comments.length > 1">
                <button type="button" v-for="(label, id) in { new: 'New', old: 'Old', top: 'Top' }"
                    :key="id" :class="{ active: sort === id }" :aria-pressed="sort === id ? 'true' : 'false'"
                    @click="sort = id; load()">{{ label }}</button>
            </div>
        </div>

        <form class="comment-form" v-if="user" @submit.prevent="post(null)">
            <textarea v-model="draft" rows="2" :maxlength="maxLength" placeholder="Write a comment" aria-label="Write a comment"></textarea>
            <button class="button button-small" type="submit" :disabled="busy || !draft.trim()">Post</button>
        </form>
        <p class="muted" v-else><a href="/login">Log in</a> to write a comment.</p>

        <p class="error" v-if="error" role="alert">{{ error }}</p>
        <p class="muted" v-if="!loading && !comments.length">No comments yet.</p>

        <ol class="comment-list" v-if="comments.length">
            <li v-for="entry in flat" :key="entry.id" class="comment" :class="{ 'is-reply': entry.parent_id }">
                <img class="comment-avatar" :src="avatarOf(entry.user_id)" alt="" width="36" height="36" loading="lazy">

                <div class="comment-body">
                    <p class="comment-meta">
                        <a v-if="users[entry.user_id]" :href="'/u/' + entry.user_id">{{ users[entry.user_id].username }}</a>
                        <span v-else>Unknown player</span>
                        <span class="muted">{{ fmtRelative(entry.created_at) }}{{ entry.edited_at ? ", edited" : "" }}</span>
                        <span class="muted" v-if="entry.pinned"><i class="fas fa-thumbtack" aria-hidden="true"></i> Pinned</span>
                    </p>

                    <form v-if="editing === entry.id" class="comment-form" @submit.prevent="edit(entry)">
                        <textarea v-model="editDraft" rows="2" :maxlength="maxLength" aria-label="Edit comment"></textarea>
                        <button class="button button-small" type="submit" :disabled="busy || !editDraft.trim()">Save</button>
                        <button class="button button-ghost button-small" type="button" @click="editing = 0">Cancel</button>
                    </form>
                    <!-- Plain text on purpose: players write this. -->
                    <p class="comment-text" v-else :class="{ muted: entry.deleted_at }">{{ entry.deleted_at ? "This comment was deleted." : entry.message }}</p>

                    <p class="comment-actions" v-if="!entry.deleted_at">
                        <button type="button" class="comment-vote" :class="{ active: votes.includes(entry.id) }"
                            :disabled="!user || busy || entry.user_id === user.id"
                            :aria-pressed="votes.includes(entry.id) ? 'true' : 'false'"
                            :aria-label="'Vote for this comment, ' + entry.votes_count + ' votes'" @click="vote(entry)">
                            <i class="fas fa-arrow-up" aria-hidden="true"></i> {{ entry.votes_count }}</button>
                        <button type="button" class="link-button" v-if="user && !entry.parent_id"
                            @click="replying = replying === entry.id ? 0 : entry.id; replyDraft = ''">Reply</button>
                        <button type="button" class="link-button" v-if="user && entry.user_id === user.id"
                            @click="editing = entry.id; editDraft = entry.message">Edit</button>
                        <button type="button" class="link-button" v-if="user && (entry.user_id === user.id || isModerator)"
                            @click="remove(entry)">Delete</button>
                        <button type="button" class="link-button" v-if="isModerator && !entry.parent_id" :disabled="busy"
                            @click="pin(entry)">{{ entry.pinned ? "Unpin" : "Pin" }}</button>
                        <button type="button" class="link-button" v-if="!entry.parent_id && entry.replies_count && !replies[entry.id]"
                            @click="loadReplies(entry)">Show {{ entry.replies_count }} {{ entry.replies_count === 1 ? "reply" : "replies" }}</button>
                    </p>

                    <form v-if="replying === entry.id" class="comment-form" @submit.prevent="post(entry)">
                        <textarea v-model="replyDraft" rows="2" :maxlength="maxLength" placeholder="Write a reply" aria-label="Write a reply"></textarea>
                        <button class="button button-small" type="submit" :disabled="busy || !replyDraft.trim()">Reply</button>
                    </form>
                </div>
            </li>
        </ol>

        <button class="button button-ghost button-small" type="button" v-if="more" :disabled="busy" @click="loadMore">Show more</button>
    </section>
</template>

<script>
    /**
     * The comments under a beatmap set or a news post. They live in lazer.jar, where the game shows the same ones;
     * without a lazer server the card is not there at all.
     */
    app.component("comment-list", {
        template: "#comment-list",
        props: {
            // beatmapset or news_post
            type: { type: String, required: true },
            target: { type: Number, required: true }
        },
        data: () => ({
            loading: true, busy: false, error: "", available: false, sort: "new", maxLength: 1000,
            comments: [], replies: {}, users: {}, votes: [], total: 0, page: 1, more: false,
            draft: "", replying: 0, replyDraft: "", editing: 0, editDraft: ""
        }),
        computed: {
            user() {
                return this.$koneko.user;
            },
            // Draws the button only; lazer.jar checks the rights of the account itself.
            isModerator() {
                return !!this.user && ((this.user.priv || 0) & ((1 << 12) | (1 << 13) | (1 << 14))) !== 0;
            },
            flat() {
                return this.comments.flatMap(entry => [entry].concat(this.replies[entry.id] || []));
            }
        },
        methods: {
            query(extra) {
                return "/data/lazer/comments?commentable_type=" + this.type + "&commentable_id=" + this.target + (extra || "");
            },
            take(body) {
                (body.users || []).forEach(user => { this.users[user.id] = user; });
                this.votes = this.votes.concat(body.user_votes || []);

                return body.comments || [];
            },
            async load() {
                try {
                    const body = await this.session("GET", this.query("&sort=" + this.sort));

                    this.votes = [];
                    this.replies = {};
                    const pinned = body.pinned_comments || [];

                    this.comments = pinned.concat(this.take(body).filter(entry => !entry.pinned));
                    this.total = Number(body.total || this.comments.length);
                    this.available = true;
                    this.page = 1;
                    this.more = !!body.has_more;
                } catch (e) {
                    // Comments are an extra: a page is complete without them.
                } finally {
                    this.loading = false;
                }
            },
            loadMore() {
                return this.run(async () => {
                    const body = await this.session("GET", this.query("&sort=" + this.sort + "&page=" + (this.page + 1)));

                    this.page++;
                    this.more = !!body.has_more;
                    this.comments = this.comments.concat(this.take(body).filter(entry => !entry.pinned));
                });
            },
            // shortcut: the first 50 replies, add paging here when a comment ever gets more.
            async loadReplies(entry) {
                try {
                    this.replies[entry.id] = this.take(await this.session("GET", this.query("&sort=old&parent_id=" + entry.id)));
                } catch (e) {
                    this.error = e.message;
                }
            },
            async run(work) {
                this.busy = true;
                this.error = "";

                try {
                    await work();
                } catch (e) {
                    this.error = e.message;
                } finally {
                    this.busy = false;
                }
            },
            post(parent) {
                return this.run(async () => {
                    await this.session("POST", "/data/lazer/comments", {
                        commentable_type: this.type, commentable_id: this.target,
                        message: parent ? this.replyDraft : this.draft, parent_id: parent ? parent.id : undefined
                    });

                    if (parent) {
                        this.replying = 0;
                        parent.replies_count++;
                        await this.loadReplies(parent);
                    } else {
                        this.draft = "";
                        this.sort = "new";
                        await this.load();
                    }
                });
            },
            edit(entry) {
                return this.run(async () => {
                    await this.session("PUT", "/data/lazer/comments/" + entry.id, { message: this.editDraft });
                    entry.message = this.editDraft.trim();
                    entry.edited_at = new Date().toISOString();
                    this.editing = 0;
                });
            },
            async remove(entry) {
                if (!await this.ask({ title: "Delete this comment?", confirm: "Delete", danger: true })) return;

                return this.run(async () => {
                    await this.session("DELETE", "/data/lazer/comments/" + entry.id);
                    entry.deleted_at = new Date().toISOString();
                });
            },
            pin(entry) {
                return this.run(async () => {
                    await this.session(entry.pinned ? "DELETE" : "POST", "/data/lazer/comments/" + entry.id + "/pin");
                    await this.load();
                });
            },
            vote(entry) {
                const voted = this.votes.includes(entry.id);

                return this.run(async () => {
                    await this.session(voted ? "DELETE" : "POST", "/data/lazer/comments/" + entry.id + "/vote");
                    entry.votes_count += voted ? -1 : 1;
                    this.votes = voted ? this.votes.filter(id => id !== entry.id) : this.votes.concat(entry.id);
                });
            }
        },
        created() {
            if (this.$koneko.lazerEnabled) this.load();
        }
    });
</script>
