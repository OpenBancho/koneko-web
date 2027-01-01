<template id="discussion-list">
    <section class="card comments" v-if="available" id="discussion">
        <div class="comments-head">
            <h2>Discussion <span class="muted" v-if="open">({{ open }} open)</span></h2>

            <div class="segments" role="group" aria-label="Difficulty" v-if="difficulties.length > 1 && posts.length">
                <button type="button" :class="{ active: !onlyMap }" :aria-pressed="onlyMap ? 'false' : 'true'" @click="onlyMap = false">All</button>
                <button type="button" :class="{ active: onlyMap }" :aria-pressed="onlyMap ? 'true' : 'false'" @click="onlyMap = true">This difficulty</button>
            </div>
        </div>

        <form class="comment-form" v-if="user" @submit.prevent="post(null)">
            <textarea v-model="draft" rows="2" maxlength="5000" aria-label="What to say about the beatmap"
                placeholder="What could be better? Copy a place from the editor to point at it: 00:12:345 (1,2) -"></textarea>
            <select-box><select v-model="kind" aria-label="Kind">
                <option v-for="(entry, id) in kinds" :key="id" :value="id">{{ entry.label }}</option>
            </select></select-box>
            <select-box><select v-model.number="target" aria-label="About" v-if="difficulties.length > 1">
                <option :value="0">All difficulties</option>
                <option v-for="map in difficulties" :key="map.id" :value="map.id">{{ map.version }}</option>
            </select></select-box>
            <button class="button button-small" type="submit" :disabled="busy || !draft.trim()">Post</button>
        </form>
        <p class="muted" v-else><a href="/login">Log in</a> to help the mapper.</p>

        <p class="error" v-if="error" role="alert">{{ error }}</p>
        <p class="muted" v-if="!shown.length">Nothing here yet.</p>

        <ol class="comment-list" v-if="shown.length">
            <li v-for="entry in shown" :key="entry.id" class="comment" :class="{ 'is-reply': entry.parent_id, 'is-resolved': entry.resolved }">
                <img class="comment-avatar" :src="avatarOf(entry.user_id)" alt="" width="36" height="36" loading="lazy">

                <div class="comment-body">
                    <p class="comment-meta">
                        <a v-if="users[entry.user_id]" :href="'/u/' + entry.user_id">{{ users[entry.user_id].username }}</a>
                        <span class="muted" v-if="entry.user_id === mapper">Mapper</span>
                        <span v-if="kinds[entry.message_type]"><i :class="kinds[entry.message_type].icon" aria-hidden="true"></i> {{ kinds[entry.message_type].label }}</span>
                        <span class="muted" v-if="versionOf(entry)">{{ versionOf(entry) }}</span>
                        <span class="muted">{{ fmtRelative(entry.created_at) }}{{ entry.edited_at ? ", edited" : "" }}</span>
                        <span v-if="entry.resolved"><i class="fas fa-check" aria-hidden="true"></i> Resolved</span>
                        <span v-if="entry.kudosu" title="This post helped"><i class="fas fa-star" aria-hidden="true"></i> Kudosu</span>
                    </p>

                    <form v-if="editing === entry.id" class="comment-form" @submit.prevent="change(entry, { message: editDraft })">
                        <textarea v-model="editDraft" rows="2" maxlength="5000" aria-label="Edit"></textarea>
                        <button class="button button-small" type="submit" :disabled="busy || !editDraft.trim()">Save</button>
                        <button class="button button-ghost button-small" type="button" @click="editing = 0">Cancel</button>
                    </form>
                    <!-- Plain text on purpose: players write this. -->
                    <p class="comment-text" v-else :class="{ muted: entry.deleted_at }"><a v-if="entry.timestamp !== null && !entry.deleted_at"
                        :href="'osu://edit/' + moment(entry.timestamp)" title="Open this place in the editor">{{ moment(entry.timestamp) }}</a>{{ textOf(entry) }}</p>

                    <p class="comment-actions" v-if="user && !entry.deleted_at">
                        <button type="button" class="link-button" v-if="!entry.parent_id"
                            @click="replying = replying === entry.id ? 0 : entry.id; replyDraft = ''">Reply</button>
                        <button type="button" class="link-button" v-if="entry.can_be_resolved && (entry.user_id === user.id || decides)" :disabled="busy"
                            @click="change(entry, { resolved: !entry.resolved })">{{ entry.resolved ? "Open again" : "Resolve" }}</button>
                        <button type="button" class="link-button" v-if="decides && entry.user_id !== user.id && !['praise', 'note'].includes(entry.message_type)"
                            :disabled="busy" @click="kudosu(entry)">{{ entry.kudosu ? "Take the kudosu back" : "Give kudosu" }}</button>
                        <button type="button" class="link-button" v-if="entry.user_id === user.id"
                            @click="editing = entry.id; editDraft = entry.message">Edit</button>
                        <button type="button" class="link-button" v-if="entry.user_id === user.id || isStaff" @click="remove(entry)">Delete</button>
                    </p>

                    <form v-if="replying === entry.id" class="comment-form" @submit.prevent="post(entry)">
                        <textarea v-model="replyDraft" rows="2" maxlength="5000" placeholder="Write a reply" aria-label="Write a reply"></textarea>
                        <button class="button button-small" type="submit" :disabled="busy || !replyDraft.trim()">Reply</button>
                    </form>
                </div>
            </li>
        </ol>
    </section>
</template>

<script>
    /** What players say to make a beatmap better. It lives in lazer.jar like the comments, and is not there without it. */
    app.component("discussion-list", {
        template: "#discussion-list",
        props: {
            set: { type: Object, required: true },
            difficulties: { type: Array, required: true },
            selected: { type: Object, default: null }
        },
        data: () => ({
            available: false, busy: false, error: "", posts: [], users: {}, open: 0, mapper: 0, onlyMap: false,
            draft: "", kind: "suggestion", target: 0, replying: 0, replyDraft: "", editing: 0, editDraft: "",
            kinds: {
                suggestion: { label: "Suggestion", icon: "far fa-circle" }, problem: { label: "Problem", icon: "fas fa-exclamation-circle" },
                praise: { label: "Praise", icon: "fas fa-heart" }, note: { label: "Note", icon: "far fa-sticky-note" }
            }
        }),
        computed: {
            user() {
                return this.$koneko.user;
            },
            // These draw the buttons only; lazer.jar checks the rights of the account itself.
            isStaff() {
                return !!this.user && ((this.user.priv || 0) & ((1 << 12) | (1 << 13) | (1 << 14))) !== 0;
            },
            decides() {
                return this.isStaff || (!!this.user && this.user.id === this.mapper);
            },
            shown() {
                return this.posts.filter(post => !this.onlyMap || !post.beatmap_id || !this.selected || post.beatmap_id === this.selected.id)
                    .flatMap(post => [post].concat(post.replies));
            }
        },
        methods: {
            versionOf(entry) {
                const map = this.difficulties.find(one => one.id === entry.beatmap_id);

                return map ? map.version : "";
            },
            moment(time) {
                const part = (value, length) => String(value).padStart(length, "0");

                return part(Math.floor(time / 60000), 2) + ":" + part(Math.floor(time / 1000) % 60, 2) + ":" + part(time % 1000, 3);
            },
            // The place in the song is a link of its own.
            textOf(entry) {
                if (entry.deleted_at) return "This post was deleted.";

                return entry.timestamp === null ? entry.message : entry.message.replace(/^\s*\d{2,3}:\d{2}[:.]\d{3}/, "");
            },
            take(body) {
                body.users.forEach(user => { this.users[user.id] = user; });
                this.posts = body.discussions;
                this.open = body.open;
                this.mapper = body.mapper_id;
            },
            async load() {
                try {
                    this.take(await this.session("GET", "/data/lazer/discussions?beatmapset_id=" + this.set.set_id));
                    this.available = true;
                } catch (e) {
                    // An extra: the page is complete without it.
                }
            },
            async send(method, path, body) {
                this.busy = true;
                this.error = "";

                try {
                    this.take(await this.session(method, "/data/lazer/discussions" + path, body));
                    return true;
                } catch (e) {
                    this.error = e.message;
                    return false;
                } finally {
                    this.busy = false;
                }
            },
            async post(parent) {
                const done = await this.send("POST", "", parent ? { parent_id: parent.id, message: this.replyDraft }
                    : { beatmapset_id: this.set.set_id, beatmap_id: this.target, message_type: this.kind, message: this.draft });

                if (done && parent) this.replying = 0;
                else if (done) this.draft = "";
            },
            async change(entry, body) {
                if (await this.send("PUT", "/" + entry.id, body)) this.editing = 0;
            },
            kudosu(entry) {
                return this.send(entry.kudosu ? "DELETE" : "POST", "/" + entry.id + "/kudosu");
            },
            async remove(entry) {
                if (await this.ask({ title: "Delete this post?", confirm: "Delete", danger: true })) return this.send("DELETE", "/" + entry.id);
            }
        },
        created() {
            if (this.$koneko.lazerEnabled) this.load();
        }
    });
</script>
