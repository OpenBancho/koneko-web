<template id="admin-chat-view">
    <div class="admin-page">
        <header class="admin-head">
            <h1>Chat</h1>
            <p class="muted">What was written in the public channels of both games<template v-if="days"> in the last {{ days }} days</template>. Private messages are not kept.</p>
        </header>

        <section class="card">
            <form class="admin-search" role="search" @submit.prevent="go(0)">
                <input class="filter-input" type="search" v-model="text" aria-label="Message" placeholder="Part of a message">
                <input class="filter-input" type="search" v-model="name" aria-label="Player" placeholder="Player">
                <select-box><select v-model="channel" aria-label="Channel" @change="go(0)">
                    <option value="">Every channel</option>
                    <option v-for="one in channels" :key="one" :value="one">{{ one }}</option>
                </select></select-box>
                <button class="button" type="submit">Search</button>
            </form>

            <load-state :loading="loading" :failed="failed" :empty="!messages.length" :rows="6" title="No messages"
                @retry="load"></load-state>

            <ul class="chat-log" v-if="!loading && !failed && messages.length">
                <li v-for="one in messages" :key="one.id">
                    <time class="muted small" :datetime="one.time" :title="fmtDateTime(one.time)">{{ fmtRelative(one.time) }}</time>
                    <span class="muted small">{{ one.channel }}</span>
                    <a :href="'/admin/players/' + one.user_id">{{ one.name || one.user_id }}</a>
                    <span class="chat-log-text">{{ one.message }}</span>
                </li>
            </ul>

            <page-pager v-if="!failed" :offset="offset" :limit="limit" :total="count" @go="go"></page-pager>
        </section>
    </div>
</template>

<script>
    app.component("admin-chat-view", {
        template: "#admin-chat-view",
        data() {
            const query = new URLSearchParams(window.location.search);

            return {
                loading: true, failed: "", messages: [], channels: [], days: 0, count: 0, limit: 50, run: 0,
                text: query.get("q") || "", name: query.get("name") || "", channel: query.get("channel") || "",
                offset: Math.max(0, parseInt(query.get("from"), 10) || 0)
            };
        },
        methods: {
            async load() {
                const run = ++this.run;
                const query = { q: this.text.trim(), name: this.name.trim(), channel: this.channel };

                this.keepAddress({ ...query, from: this.offset });
                this.loading = true;
                this.failed = "";

                try {
                    const answer = await this.session("GET", "/admin/api/chat?" + new URLSearchParams({ ...query, offset: this.offset, limit: this.limit }));

                    if (run !== this.run) return;

                    this.messages = answer.results;
                    this.channels = answer.channels;
                    this.days = answer.days;
                    this.count = answer.count;
                } catch (e) {
                    if (run === this.run) this.failed = e.message;
                } finally {
                    if (run === this.run) this.loading = false;
                }
            },
            go(offset) {
                this.offset = offset;
                this.load();
            }
        },
        created() {
            this.setTitle("Chat");
            this.load();
        }
    });
</script>
