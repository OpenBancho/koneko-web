<template id="admin-log-list">
    <div class="admin-logs">
        <form class="admin-search" role="search" @submit.prevent="go(0)">
            <input class="filter-input" type="search" v-model="search" v-if="!userId" aria-label="Name"
                placeholder="Name of a player or staff member">
            <select-box><select v-model="action" aria-label="Kind" @change="go(0)">
                <option value="">Everything</option>
                <option v-for="(label, id) in labels" :key="id" :value="id">{{ label }}</option>
            </select></select-box>
            <button class="button" type="submit" v-if="!userId">Search</button>
        </form>

        <load-state :loading="loading" :failed="failed" :empty="!entries.length" :rows="6" title="Nothing recorded"
            @retry="load"></load-state>

        <template v-if="!loading && !failed && entries.length">
            <p class="muted small">{{ fmtNumber(count) }} {{ count === 1 ? "entry" : "entries" }}</p>

            <details class="log-entry" v-for="entry in entries" :key="entry.id">
                <summary>
                    <span class="admin-badge" :class="tone(entry.action)">{{ label(entry.action) }}</span>
                    <span class="log-entry-text">
                        <span class="log-entry-who">
                            <strong>{{ entry.from_name }}</strong>
                            <template v-if="target(entry)"> &rarr; {{ target(entry) }}</template>
                        </span>
                        <span class="log-entry-reason muted" v-if="entry.message">{{ entry.message }}</span>
                    </span>
                    <time class="muted small" :datetime="entry.time" :title="fmtDateTime(entry.time)">{{ fmtRelative(entry.time) }}</time>
                    <i class="fas fa-chevron-down" aria-hidden="true"></i>
                </summary>

                <div class="log-entry-more">
                    <p class="log-entry-message" :class="{ muted: !entry.message }">{{ entry.message || "No reason was given." }}</p>
                    <dl class="service-facts">
                        <div>
                            <dt>{{ entry.action === "report" ? "Reported by" : "Done by" }}</dt>
                            <dd><a v-if="entry.from_id" :href="'/admin/players/' + entry.from_id">{{ entry.from_name }}</a>
                                <template v-else>{{ entry.from_name }}</template></dd>
                        </div>
                        <div v-if="entry.action === 'rank'">
                            <dt>Beatmap</dt>
                            <dd><a :href="'/b/' + entry.to_id">{{ entry.to_id }}</a></dd>
                        </div>
                        <div v-else-if="target(entry)">
                            <dt>Player</dt>
                            <dd><a :href="'/admin/players/' + entry.to_id">{{ entry.to_name }}</a></dd>
                        </div>
                        <div><dt>When</dt><dd>{{ fmtDateTime(entry.time) }}</dd></div>
                        <div><dt>Entry</dt><dd>#{{ entry.id }}</dd></div>
                    </dl>
                </div>
            </details>
        </template>

        <page-pager v-if="!failed" :offset="offset" :limit="limit" :total="count" :stay="!!userId" @go="go"></page-pager>
    </div>
</template>

<script>
    /** What staff did and what players reported, newest first: one line each, and the rest after a click. */
    app.component("admin-log-list", {
        template: "#admin-log-list",
        props: {
            /** Only what happened to this account. Without it, everything, with the filters kept in the address bar. */
            userId: { type: Number, default: 0 }
        },
        data() {
            const query = new URLSearchParams(this.userId ? "" : window.location.search);

            return {
                loading: true, failed: "", entries: [], count: 0, limit: this.userId ? 10 : 25, run: 0,
                search: query.get("q") || "", action: query.get("kind") || "",
                offset: Math.max(0, parseInt(query.get("from"), 10) || 0),
                labels: {
                    restrict: "Restricted", unrestrict: "Unrestricted", silence: "Silenced", unsilence: "Unsilenced",
                    report: "Reported", note: "Note", wipe: "Wiped", supporter: "Supporter", privileges: "Privileges",
                    group: "Groups", clan: "Clan", name: "Renamed", country: "Country", profile: "Profile cleaned",
                    "password-reset": "Password link", rank: "Beatmap", settings: "Settings", recalc: "Recalculated",
                    score_delete: "Score deleted", score_restore: "Scores restored"
                }
            };
        },
        methods: {
            label(action) {
                return this.labels[action] || String(action).replace(/_/g, " ");
            },
            tone(action) {
                if (["restrict", "wipe", "score_delete"].includes(action)) return "is-bad";
                if (["silence", "privileges", "name", "report", "profile", "password-reset"].includes(action)) return "is-warn";
                if (["unrestrict", "unsilence", "supporter", "score_restore", "vouch", "vouch_revoke"].includes(action)) return "is-good";

                return "";
            },
            /** Whom it was done to, where the page does not say so already. */
            target(entry) {
                if (entry.action === "rank") return "beatmap " + entry.to_id;

                return this.userId || entry.to_id === entry.from_id ? "" : entry.to_name;
            },
            async load() {
                const run = ++this.run;
                const query = { offset: this.offset, limit: this.limit };

                if (this.action) query.action = this.action;

                if (this.userId) {
                    query.user_id = this.userId;
                } else {
                    query.q = this.search.trim();
                    this.keepAddress({ q: query.q, kind: this.action, from: this.offset });
                }

                this.loading = true;
                this.failed = "";

                try {
                    const answer = await this.session("GET", "/admin/api/logs?" + new URLSearchParams(query));

                    if (run !== this.run) return;

                    this.entries = answer.results;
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
            this.load();
        }
    });
</script>
