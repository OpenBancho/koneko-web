<template id="admin-removed-scores">
    <div class="admin-logs">
        <p class="muted small" v-if="days">Everything here can be restored for {{ days === 1 ? "one day" : fmtNumber(days) + " days" }}. After that it is deleted for good.</p>

        <load-state :loading="loading" :failed="failed" :empty="!removals.length" :rows="3"
            :title="userId ? 'No scores were removed' : 'Nobody was wiped'" @retry="load"></load-state>

        <div class="admin-request-list" v-if="!loading && !failed && removals.length">
            <article class="admin-request" v-for="removal in removals" :key="removal.id">
                <div class="admin-request-text">
                    <span class="admin-request-title">
                        <a v-if="!userId" :href="'/admin/players/' + removal.user_id">{{ removal.user_name || "Player " + removal.user_id }}</a>
                        <template v-else>{{ what(removal) }}</template>
                    </span>
                    <span class="admin-request-meta" v-if="!userId">{{ what(removal) }}</span>
                    <span class="admin-request-meta" v-if="removal.reason">{{ removal.reason }}</span>
                    <span class="admin-request-meta">
                        By {{ removal.actor_name || "the server" }},
                        <time :title="fmtDateTime(removal.time * 1000)">{{ fmtRelative(removal.time * 1000) }}</time>.
                        <time :title="fmtDateTime(removal.expires_at * 1000)">{{ left(removal) }}</time>
                    </span>
                </div>

                <div class="admin-request-actions" v-if="can(removal.kind === 'wipe' ? 'wipe' : 'restrict')">
                    <button class="button button-small" type="button" @click="ask(removal)">Restore</button>
                </div>
            </article>
        </div>

        <page-pager v-if="!failed" :offset="offset" :limit="limit" :total="count" :stay="!!userId" @go="go"></page-pager>

        <admin-action-dialog :open="!!chosen" title="Restore scores" :text="chosen ? question(chosen) : ''" confirm-label="Restore"
            :busy="busy" :error="error" @close="chosen = null" @submit="restore"></admin-action-dialog>
    </div>
</template>

<script>
    /** Wipes and deleted scores that can still come back: those of one player, or the wipes of all. */
    app.component("admin-removed-scores", {
        template: "#admin-removed-scores",
        props: {
            userId: { type: Number, default: 0 },
            can: { type: Function, default: () => () => false }
        },
        emits: ["restored"],
        data() {
            return {
                loading: true, failed: "", removals: [], count: 0, days: 0, offset: 0, limit: this.userId ? 10 : 25,
                chosen: null, busy: false, error: ""
            };
        },
        methods: {
            what(removal) {
                if (removal.kind === "wipe") {
                    return "Wipe of " + this.modeName(removal.mode) + ", " + this.fmtNumber(removal.scores)
                        + (removal.scores === 1 ? " score" : " scores");
                }

                return (removal.beatmap || "Score " + removal.score_id) + ", " + this.modeName(removal.mode) + ", "
                    + removal.grade + ", " + this.fmtNumber(Math.round(removal.pp)) + "pp";
            },
            left(removal) {
                const days = Math.ceil((removal.expires_at * 1000 - Date.now()) / 86400000);

                return days < 1 ? "Will be deleted within the hour." : days === 1 ? "One day left." : this.fmtNumber(days) + " days left.";
            },
            question(removal) {
                return this.what(removal) + (removal.kind === "wipe"
                    ? ". The scores and statistics are added to what the player reached since the wipe. On every beatmap the better score counts."
                    : ". On this beatmap the better score of the player counts again.");
            },
            ask(removal) {
                this.error = "";
                this.chosen = removal;
            },
            go(offset) {
                this.offset = offset;
                this.load();
            },
            async load() {
                this.loading = true;
                this.failed = "";
                try {
                    const answer = await this.session("GET", "/admin/api/removed-scores?offset=" + this.offset + "&limit=" + this.limit
                        + (this.userId ? "&user_id=" + this.userId : ""));

                    this.removals = answer.removals;
                    this.count = answer.count;
                    this.days = answer.restore_days;
                } catch (e) {
                    this.failed = e.message || "The removed scores could not be loaded.";
                } finally {
                    this.loading = false;
                }
            },
            async restore() {
                this.busy = true;
                this.error = "";
                try {
                    await this.session("POST", "/admin/api/restore-scores", { id: this.chosen.id });
                    this.chosen = null;
                    this.offset = 0;
                    await this.load();
                    this.$emit("restored");
                } catch (e) {
                    this.error = e.message || "The scores could not be restored.";
                } finally {
                    this.busy = false;
                }
            }
        },
        created() {
            this.load();
        }
    });
</script>
